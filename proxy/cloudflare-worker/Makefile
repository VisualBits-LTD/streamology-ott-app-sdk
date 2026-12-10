.PHONY: bootstrap validate test build smoke
# Stable targets (see root Makefile). Run via: make <target> COMPONENT=proxy/cloudflare-worker

bootstrap:
	nice -n 19 npm install

validate:
	nice -n 19 npm run typecheck
	@python3 -c "import json;json.load(open('../conformance/cases.json'))"

test:
	nice -n 19 npm test

build:
	nice -n 19 npm run build

# Local smoke: boots `wrangler dev` with placeholder config and checks an unauthenticated request is rejected.
smoke:
	@set -e; \
	nice -n 19 npx wrangler dev --port 8799 --var STREAMOLOGY_API_BASE_URL:https://api.example.com --var TOKEN_SIGNING_KEY:SMOKE-KEY --var STREAMOLOGY_APP_TOKEN:SMOKE-TOKEN > .smoke.log 2>&1 & pid=$$!; \
	trap 'kill $$pid 2>/dev/null; rm -f .smoke.log' EXIT; \
	for i in $$(seq 1 30); do curl -s -o /dev/null http://127.0.0.1:8799/streams && break; sleep 1; done; \
	code=$$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8799/streams); \
	post=$$(curl -s -o /dev/null -w '%{http_code}' -X POST http://127.0.0.1:8799/clips); \
	echo '{"component":"proxy/cloudflare-worker","target":"smoke","unauthenticated_get":'$$code',"unauthenticated_post":'$$post'}'; \
	[ "$$code" = 401 ] && [ "$$post" = 401 ]
