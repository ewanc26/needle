# Testing against Atmosphere in a Box

**Early alpha.** Needle and redthat are both early alpha. This harness, its settings and the records it writes may break or change without notice, and a passing run does not make Needle ready to rely on.

[Atmosphere in a Box](https://tangled.org/kandake.africa/atmosphereinabox) (AIAB) is a private AT Protocol network on your own machine. Needle's JVM harness seeds a made-up circle into it, reads it back with the same reader the apps use, and tries the shared write path.

## What this proves, and what it does not

AIAB's PDS is the reference one (`@atproto/pds` 0.6.0 in the image AIAB pinned on 23 December 2026), and it serves permissioned spaces. So the spaces, policies, credentials and records are real.

**It does show** that Needle's reader works against the reference PDS: handle and DID resolution, the space credential and request signatures, finding writers on a second PDS, decoding, vote tally, thread assembly, following one writer's records past the first page, asking for smaller pages when long posts make one too big (for a member and for the circle's own account), a `!hide` label on a comment and a `!takedown` label on a post from the circle, and refusal by a space that is not public.

**For writing,** it shows that a post, a comment, a reply and a vote built by the shared core are stored by the reference PDS, read back through the reader (post and comment CIDs matching those returned), and can be deleted again. A post or comment sent again under the same key is refused as `RecordAlreadyExists`, and the first one stands. When the answer to a post's creation, a vote or a post's deletion is thrown away after the PDS has acted, the write is reported as unknown and can be checked by its key. The test simulates that loss above HTTP, so it is not a real network fault. The write path is shared code only: no app can reach it.

**It does not show** anything about redthat's own layer, none of which is in AIAB:

- The circle is an ordinary sandbox account standing in for a group. There is no group host, `org.atgrp` joining or membership.
- The `at.redth.authParticipate` and `authManage` permission sets are never requested. The seeder and the write tests sign in with a password, inside the sandbox only, so they say nothing about OAuth, DPoP or scopes.
- The spaces use the stock `memberspace` policy, open to public writes. redthat's own policy and moderation are not reproduced.
- There is no redthat AppView or web API, and no stand-in for one.
- Needle cannot sign in, so neither app can write. Facets, pictures, embeds and self-labels are not written.
- A stored record is not an accepted one. On 24 December 2026 the PDS also took a write aimed at a circle that is not public, and one aimed at an account with no forum space.
- Only record listing is paged here. Paging through writers and credential renewal are still only covered by fixtures.
- Only the JVM is tested. The iOS and Android apps cannot be pointed at a sandbox.

## Bring up a sandbox

You need Docker with Compose, Go 1.27 and an AIAB checkout. Use a workspace of its own, with two PDSes and two users on each, so that other sandboxes are left alone.

```bash
cd atmosphereinabox && go install ./cmd/aiab
aiab init ~/needle-aiab && cd ~/needle-aiab
aiab create --pds 2 --users-per-pds 2 --project needle-aiab --subnet 172.30.231.0/24
aiab check
aiab up --build
aiab seed
aiab smoke
```

Pick a subnet no other Docker network or VPN uses. The full-stack preset is not needed.

Do not run `aiab access enable` for this. The harness needs no change to `/etc/hosts` or to system trust.

## Open a way in

The sandbox publishes no ports. This starts a proxy on `127.0.0.1:8888` that tunnels to sandbox names and nothing else, from the Needle checkout:

```bash
tools/aiab/proxy.sh up needle-aiab
```

AIAB has its own `browser-proxy` service. In the checkout used here (`e3b32aa`) it listened on a random port instead of 8888, so Needle does not use it. `ProxyHandler` takes its configuration by value and fills the default port into its own copy, leaving `RunProxy` to listen with an empty address.

## Run the harness

```bash
cd Android
NEEDLE_AIAB_STATE="$HOME/needle-aiab/state" ./gradlew :shared:jvmTest
```

Without `NEEDLE_AIAB_STATE` the ten sandbox tests are skipped. With it set, a sandbox that is missing or unreachable fails them, except the one where signing in cannot connect on purpose, which needs only the state files.

The harness writes to the four seeded accounts:

| Account | Part |
|---------|------|
| first on the first PDS | the circle: its profile, topics, a post, a vote and two removals |
| second on the first PDS | a post, two comments and votes |
| first on the second PDS | two posts, comments and a vote |
| second on the second PDS | owns a circle that is not public, and writes 101 posts into the public one, to need a second page |

Seeded records have fixed keys, so seeding again is safe. The write test adds a post by the second account on the first PDS, with comments and a vote. The lost-answer test adds a post and a comment by the same account, and a vote by the first account on the second PDS. The long-page tests add 75 posts of 120,000 bytes each, by the second account on the first PDS and then by the circle. Each deletes what it added when it ends.

To point Needle's reader at the circle yourself:

```bash
NEEDLE_AIAB_STATE="$HOME/needle-aiab/state" \
  ./gradlew :shared:readCircle --args="user1.pds1.atmosbox.test"
```

## Settings

All are environment variables, read only by the JVM test code. Production defaults are built in and unchanged.

| Variable | Default | Purpose |
|----------|---------|---------|
| `NEEDLE_AIAB_STATE` | none, which turns the harness off | absolute path to the workspace's `state/` |
| `NEEDLE_AIAB_PROXY` | `http://127.0.0.1:8888` | the proxy. Set `NEEDLE_PROXY_PORT` for `proxy.sh` to match |
| `NEEDLE_AIAB_PLC_URL` | `plc` in `manifest.json` | PLC directory |
| `NEEDLE_AIAB_RESOLVER_URL` | the first PDS | asked for a handle when its well-known file does not answer |
| `NEEDLE_AIAB_CA_FILE` | `state/ca/root.crt` | the only certificate authority trusted |

There is no PDS setting, because the reader takes each PDS from the account's DID document. There is no AppView setting, because Needle calls no AppView.

## Safety

- Credentials are read from `state/accounts.json` when the tests run. They are not printed, copied or committed, and a file that will not parse is reported by path only.
- The client refuses any host outside the sandbox's domain, and the domain must end in `.test`. A sandbox run cannot reach production, and no production account is used.
- Only the public `root.crt` is read. Leave `root.key` where it is.

## Stop

```bash
tools/aiab/proxy.sh down needle-aiab
cd ~/needle-aiab && aiab down
```
