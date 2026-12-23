# Architecture note

Researched 23 December 2026. The app is called Needle (Ewan's decision, 23 December 2026). "redthat" and "redth.at" below mean the service and its lexicons.

## From Inkwell to here

| Inkwell | Here | Difference |
|---------|------|------------|
| `shared/`, `InkwellShared` | `shared/`, `NeedleShared` | No networking yet. The XCFramework is built, not committed. No Intel simulator slice. |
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

**Reading a public circle's records needs a space credential.** The public repos of both reference circles list only `org.atgrp.declaration`. `com.atproto.space.listRecords` on the group host answers `401 MissingJwt, missing space credential`, and the author's PDS answers `401 AuthMissing`. Whether a credential can be had without an account was not tested.

How redthat's web client reads, from its published bundle:

- Home, circle list, circle and post pages come from redth.at's own `/api/*` JSON routes. These are undocumented and disallowed to crawlers in `robots.txt`, so this project does not depend on them.
- For closed circles the browser assembles the circle itself: a delegation token from your PDS, a space credential, a list of writers from the group host, then each writer's records from their PDS.

The second path is what `Forum.assemble` is shaped for: one `WriterRepo` per writer. It suits single circles. A combined feed across many circles would be expensive on a phone.

Space record URIs look like `at:space/<group DID>/at.redth.forum/self/<author DID>/<collection>/<rkey>`. **This form was read from redthat's client and not confirmed against a specification**; the local `atproto` checkout (2 October 2026) has no space syntax.

## Behaviour worth matching

The shared core does:

- One vote per voter and subject; unknown directions ignored.
- Topics and `!hide` or `!takedown` labels trusted only from the group's repo.
- `topic` merged with `topics`.
- Comments show at most four images. The lexicon says "at most four" but references a shape allowing eight.
- Comments sorted by new, old or top.
- A reply's parent must be its root post or a comment in the circle.
- A `!hide` or `!takedown` label record applies until it is deleted or its `exp` passes. The published `com.atproto.label.record` has no negation field. redthat's web client ignores `exp`, so an expired removal would differ. The label's optional `cid` is ignored: the whole record is removed.

It does not yet do redthat's other orders, as observed in its web client:

- **Hot:** sign(net) × log10(|net| + 1) + seconds since 1 January 2025 ÷ 45000.
- **Best** (comments): lower bound of the Wilson score interval, z about 1.28.
- **Drama:** (ups + downs) raised to (smaller ÷ larger), zero if either is zero.

It also does not enforce lexicon length limits or bound future `createdAt` dates.

## OAuth draft

The scopes are `atproto`, `blob:image/*` and the two `authParticipate` permission sets, held in `NeedleOAuth` and checked against the draft metadata by a test. Management scopes are left out. redthat's own web client also requests explicit `space:` and `rpc:` scopes, so this list is likely incomplete until tried against a real PDS.

The custom URL scheme must be the `client_id` host reversed, so `needle.ewancroft.uk` and `uk.ewancroft.needle:/callback` change together.

## Open questions

1. **Is there already an official app?** redthat's client metadata lists `https://redth.at/oauth/app`, which redirects to `at.redth:/oauth/callback`. Worth asking its makers before going further.
2. **How should the app read?** Direct space reads only, ask redthat for a supported read API, or run our own appview. Combined feeds and circle discovery depend on this.
3. **Can a signed-out person browse?** Not found. Whether a space credential can be had without an account was not tested.
4. **Do the SDKs cope?** Whether ATProtoKit and atproto-kotlin support permissioned spaces was not checked, nor which PDSes do.
5. **Domain.** `needle.ewancroft.uk` is a placeholder. The custom URL scheme depends on it, and nothing is set up there.
6. **App Store exception.** Inkwell adds one to the AGPL. This project does not; add it before accepting outside contributions if store distribution is wanted.
