#!/bin/sh
# Starts or stops the loopback proxy into a running sandbox.
#   proxy.sh up <sandbox project>    proxy.sh down <sandbox project>
set -eu
action=${1:?up or down}
project=${2:?sandbox project name, as in state/manifest.json}
name="$project-needle-proxy"
# The sandbox already pulls this image for its PDSes, and it has Node.
image='ghcr.io/bluesky-social/pds:0.4.600@sha256:56a265473c54e76aa69902f73a6ec6eb44d90b49a40526a725bcf69ec3e22f93'
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)

case "$action" in
up)
	docker create --name "$name" --init --read-only --cap-drop ALL \
		--security-opt no-new-privileges:true --user 65534:65534 \
		-p "127.0.0.1:${NEEDLE_PROXY_PORT:-8888}:8888" \
		-v "$here/connect-proxy.mjs:/proxy.mjs:ro" \
		--entrypoint node "$image" /proxy.mjs >/dev/null
	docker network connect "${project}_atmosinabox" "$name"
	docker start "$name" >/dev/null
	echo "proxy on 127.0.0.1:${NEEDLE_PROXY_PORT:-8888}"
	;;
down) docker rm -f "$name" >/dev/null ;;
*) echo "up or down" >&2; exit 2 ;;
esac
