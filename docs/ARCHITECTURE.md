# Architecture note

> **Early alpha. Not ready for general use. Do not rely on it.**
>
> Needle is unfinished, and so is redthat, which is itself in early alpha. Features, data formats,
> lexicon handling and APIs may break or change without notice. Circles and posts may behave
> unexpectedly. There is no promise of stability or compatibility.
>
> Everything below describes the code and the protocol as they stood on the date given, not a commitment.

Researched 23 December 2026. The app is called Needle (Ewan's decision, 23 December 2026). "redthat" and "redth.at" below mean the service and its lexicons.

## From Inkwell to here

| Inkwell | Here | Difference |
|---------|------|------------|
| `shared/`, `InkwellShared` | `shared/`, `NeedleShared` | Networking is read-only and anonymous. The XCFramework is built, not committed. No Intel simulator slice. |
| `uk.ewancroft.inkwell.shared` | `uk.ewancroft.needle.shared` | |
| `SharedKMP.swift` | `iOS/Needle/SharedKMP.swift` | Same rule: wrappers only. |
| iOS bundle `uk.ewancroft.Inkwell` | `uk.ewancroft.Needle` | |
| Android `uk.ewancroft.inkwell` | `uk.ewancroft.needle` | No Hilt until there is something to inject. |
| Gradle root in `Android/` | Same | |
| SvelteKit site with live `/client-metadata.json` | Placeholder and `website/oauth/client-metadata.draft.json` | The draft is not served. |
| OAuth with DPoP, Keychain or Keystore | Planned | Not implemented. |

## What redthat is, on the wire

Checked against `com.atproto.lexicon.schema` records in the authority repos.

- `at.redth.*` is published by `did:plc:zxafuu73y227xvsr3ubkmfko` (`redth.at`); `org.atgrp.*` by `did:plc:4pt2cnpyvfgn5b7uxwn2shwv` (`lex.atgrp.org`). The `_lexicon` DNS records agree.
- A circle is a group account (`org.atgrp.declaration` in its public repo) that owns an `at.redth.forum` space, key `self`.
- Members keep `post`, `comment` and `vote` records in their own repos, inside that space. The group's repo holds `topics` and `com.atproto.label.record` removals.
- Group name, avatar and join policy (`open`, `approval`, `invite`) are `org.atgrp.about` and `org.atgrp.config` in the group's `org.atgrp.meta` space.
- Joining is `org.atgrp.requestJoin` with service auth; `org.atgrp.leaveGroup` leaves. The web client then writes `org.atgrp.confirmation` in the members space, using an extra `at.redth.following: false` field for "joined but not followed".
- A vote's record key is the **subject** author's DID, a colon and the subject's record key. The voter is whoever's repo holds it.
- There is also a personal space, `at.redth.preferences`, for hidden circles, feed choices and reading settings. Not modelled yet.
- `at.redth.*` publishes no query or procedure lexicons.
- Permission sets: `at.redth.authParticipate` (posts, comments and votes in any forum space) and `at.redth.authManage` (topics and labels in your own).

## Reading

**A public circle can be read with no account.** Needle does this in `shared/.../space/`, following [proposal 0016](https://github.com/bluesky-social/proposals/tree/main/0016-permissioned-data):

1. Resolve the circle's handle to its DID and PDS, and check the DID document claims the handle. If the handle's own `/.well-known/atproto-did` fails, this asks `public.api.bsky.app`, which tells Bluesky which circle is being read.
2. `POST com.atproto.space.authorizeSpaceSync` to that PDS with the space URI and a fresh P-256 `did:key`. With `publicRead`, no delegation token or client attestation is needed. The answer is a credential that lasts ten minutes. This is the only `POST`; the optional `notify` field is never sent, so nothing is registered.
3. `listWriters` on the same host, then `listRecords` on each writer's own PDS. Each request carries the credential and an RFC 9421 signature naming the repo asked for.

The group's name, description and join policy come from its `org.atgrp.meta` space; topics, posts, comments, votes and removals from `at.redth.forum`. redthat's web client calls the same methods.

Verified on 23 December 2026:

- `celtic-languages.redth.at` and `news.redth.at` from the JVM, and `news.redth.at` from the iOS simulator. Neither had comments or removals.
- `redthat-chatter.redth.at`, a larger public circle, for comments and nested replies, in both apps on a simulator and an emulator. Upvotes, downvotes and comment counts for the 30 posts on redthat's first page all matched its public page. That comparison used the JVM reader, not the apps.
- No removal, closed circle or credential renewal has been seen on a live redthat circle. A local network covers a `!hide` label on a comment, a `!takedown` label on a post (added 24 December) and refusal by a space that is not public. It also covers paging through one writer's records; credential renewal and paging through writers are covered by fixtures only.

The reader also runs against the reference PDS in a local network, through an opt-in harness; see [AIAB.md](AIAB.md) for what that does and does not prove.

`./gradlew :shared:readCircle` repeats the JVM read of the two reference circles and prints counts only.

The JVM and Android use Ktor's OkHttp engine. Ktor's CIO engine stops at TLS 1.2, and at least one member's PDS requires 1.3, which left that member's posts, comments and votes out.

The apps list posts newest first and comments by score, with handles only where the handle leads back to the account. Deeper replies stop indenting after six levels.

Space record URIs are `at:space/<group DID>/at.redth.forum/self/<author DID>/<collection>/<rkey>`, as the proposal defines.

Limits:

- **One circle at a time.** A read costs a DID lookup and at least one request per writer. A combined feed across many circles would be expensive on a phone.
- **No circle discovery.** Nothing in the protocol lists circles. redthat's lists come from its own `/api/*` routes, which are undocumented and disallowed to crawlers, so Needle does not use them.
- **Closed circles** need a signed-in reader and a delegation token. Not built. `org.atgrp.members` answered `SpaceNotFound` to an anonymous request.
- **Commits are not verified.** Records are trusted from each writer's PDS over TLS. Checking them needs the set-hash and MAC steps in the proposal.
- **Blobs** (avatars and pictures) are not fetched. The apps say how many pictures a post or comment has, and when a post attaches something they do not model.
- **Handles** are checked for post and comment authors. As in step 1, a failed well-known lookup asks `public.api.bsky.app`, so Bluesky may see which authors are being shown.
- **Long records.** A response over 8 MiB is refused, so a listing that gets one halves its page size, from 100, and asks again from the same place, then doubles it again while pages are under 2 MiB. A single record over 8 MiB still makes its writer unreadable, or the whole circle if it is the circle's own. A listing that reaches 5,000 records, or passes 32 MiB (128 MiB for the circle's own account), stops if anything is left. So does one with more than 16 rejected pages, plus one for each MiB read. Either marks the read as cut short; if it is the circle's own, the read fails, since its removals may be missing. The reference PDS lists records by path in reverse, so labels are read before posts and comments; in a one-off sandbox run on 25 December 2026, it was the oldest of more than 5,000 removals that were lost before this rule. There is no limit across writers, so a circle with many large writers can still use a lot of memory.
- **Repeated cursors.** A page with entries and a cursor already followed also marks the read as cut short, and fails it if the listing is of the circle account's forum records. An empty cursor is the end. The reference PDS does not repeat cursors.
- **Unreadable entries.** A listing entry with a missing field, or an invalid collection or record key, is skipped, and marks the read as cut short in the same way: it may have been a removal. So the read fails if the circle account's forum records hold such an entry, or a label without a text `val`, or a `!hide` or `!takedown` label without a text `uri`.
- **Nothing is cached.** Each open reads the whole circle again.
- **Public addresses.** Servers named by DID documents must be `https` hostnames, and redirects are refused. A hostname resolving to a private address is not detected.
- **The protocol is still moving.** Proposal 0016 is new and its method names have already changed once. Expect to follow it.

## Is there an official app?

**Yes, for iPhone, in invite-only TestFlight as of 23 December 2026.** Checked from public sources on 23 December 2026:

- [redthat's privacy policy](https://redth.at/privacy), dated 21 December 2026, covers "the website at redth.at and the redthat app for iPhone", says it is made by Brooke, and says "The app comes from Apple's App Store and TestFlight".
- [redthat's support page](https://redth.at/support) refers to notification settings in iPhone Settings.
- Brooke (`@brookie.blog`) answered requests for TestFlight invitations on Bluesky on 22 December 2026 by asking for an email address ([example](https://bsky.app/profile/brookie.blog/post/3n5ahamdaip2v)).
- On the [redthat chatter thread about a web app](https://redth.at/c/redthat-chatter.redth.at/did:plc:qdb27e65wxypmanv3dfisg7k/3n5cosr5nht26), Ewan's own reply of 23 December reports using the TestFlight build and sets out the plan for this client, on Inkwell's architecture, for both platforms. Brooke had not replied there.
- `https://redth.at/oauth/app` redirects to `at.redth:/oauth/callback`, and the site's OAuth client metadata lists it.

Not found: an App Store listing (iTunes search for "redthat" in GB and US, and a lookup of `at.redth`, a bundle ID guessed from the URL scheme), a public TestFlight link, an Android app or any statement that one is planned (Google Play search, the two pages above, Brooke's posts since 18 December), or a source repository (GitHub search).

## Behaviour worth matching

The shared core does:

- One vote per voter and subject; unknown directions ignored.
- Topics and `!hide` or `!takedown` labels trusted only from the group's repo.
- `topic` merged with `topics`.
- Comments show at most four images. The lexicon says "at most four" but references a shape allowing eight.
- Comments sorted by new, old or top.
- A reply's parent must be its root post or a comment in the circle.
- A `!hide` or `!takedown` label record applies until it is deleted or its `exp` passes. The published `com.atproto.label.record` has no negation field. redthat's web client ignores `exp`, so an expired removal would differ. The label's optional `cid` is ignored: the whole record is removed. A label whose `uri` matches no record has no effect, including one naming a whole account: proposal 0016 leaves that open and `at.redth.forum` defines no behaviour for it. From its web client's code alone, redthat appears to hide banned accounts through its own server, which Needle does not use, so Needle may show posts that redthat hides.

It does not yet do redthat's other orders, as observed in its web client:

- **Hot:** sign(net) × log10(|net| + 1) + seconds since 1 January 2025 ÷ 45000.
- **Best** (comments): lower bound of the Wilson score interval, z about 1.28.
- **Drama:** (ups + downs) raised to (smaller ÷ larger), zero if either is zero.

It does not bound future `createdAt` dates, and the reader does not enforce lexicon length limits.

## Writing

`shared/` can create text posts and comments, set and clear votes, and delete the account's own posts and comments, with `com.atproto.space` calls to the author's own PDS. It is internal, and no app can use it: signing in is a `SignedInAccount` that only the sandbox harness implements, so OAuth with DPoP has to come first.

- Lengths are checked before sending. The lexicon counts graphemes; Needle counts code points, which is stricter and may refuse emoji-heavy text.
- Post and comment keys are TIDs made on the device. Nothing is retried, and a failure says whether the write may have happened anyway. A call that is cancelled, or cut off by a coroutine timeout, says nothing, so a caller chooses the key beforehand to check; a `RecordAlreadyExists` refusal on sending it again means the record is there. The reference PDS answers that way in a local network.
- A vote's key is the subject's author and record key. A vote filed under another key is neither replaced nor cleared, and one author's post and comment sharing a key would share a vote.
- A success means the author's PDS stored the record, not that the circle accepts it. A sandbox PDS also stored writes aimed at a circle that is not public and at one with no forum space.
- Facets, pictures, embeds, languages and self-labels are not written.

## OAuth draft

The scopes are `atproto`, `blob:image/*` and the two `authParticipate` permission sets, held in `NeedleOAuth` and checked against the draft metadata by a test. Management scopes are left out. redthat's own web client also requests explicit `space:` and `rpc:` scopes, so this list is likely incomplete until tried against a real PDS.

The custom URL scheme must be the `client_id` host reversed, so `needle.ewancroft.uk` and `uk.ewancroft.needle:/callback` change together.

## Open questions

1. **Is an Android app planned upstream?** Needle's plan covers both platforms, and Android is where redthat has nothing today. Worth asking Brooke.
2. **How should combined feeds and discovery work?** Single public circles can be read directly. Anything across circles needs a supported API from redthat or our own appview.
3. **Do the SDKs cope with signing in?** Whether ATProtoKit and atproto-kotlin support `space:` scopes and `getDelegationToken` was not checked, nor which PDSes do.
4. **Domain.** `needle.ewancroft.uk` is a placeholder. The custom URL scheme depends on it, and nothing is set up there.
5. **App Store exception.** Inkwell adds one to the AGPL. This project does not; add it before accepting outside contributions if store distribution is wanted.
