# Stable targets: bootstrap | validate | test | build | smoke (root Makefile delegates here).
# Run with nice by default so agents do not starve the host; override with NICE=.
NICE ?= nice -n 19
BIN  := bin/proxy
SMOKE_ADDR := 127.0.0.1:18080

.PHONY: bootstrap validate test build smoke image

bootstrap:
	@command -v go >/dev/null || { echo '{"component":"proxy/selfhosted-go","target":"bootstrap","status":"blocked","detail":"go not installed"}'; exit 1; }
	@go version
	$(NICE) go mod download
	@echo '{"component":"proxy/selfhosted-go","target":"bootstrap","status":"passed"}'

validate:
	@test -z "$$(gofmt -l .)" || { echo "gofmt needed:"; gofmt -l .; exit 1; }
	$(NICE) go vet ./...
	@echo '{"component":"proxy/selfhosted-go","target":"validate","status":"passed"}'

test:
	$(NICE) go test -count=1 ./...
	@echo '{"component":"proxy/selfhosted-go","target":"test","status":"passed"}'

build:
	CGO_ENABLED=0 $(NICE) go build -trimpath -ldflags '-s -w' -o $(BIN) ./cmd/proxy
	@echo '{"component":"proxy/selfhosted-go","target":"build","status":"passed","artifact":"$(BIN)"}'

image:
	docker build -t streamology-ott-proxy:dev .

# Starts the binary with placeholder config (no real upstream) and checks the
# local behaviour: healthz, unauthenticated rejection, login rejection.
smoke: build
	@set -e; \
	export LISTEN_ADDR=$(SMOKE_ADDR) STREAMOLOGY_API_BASE_URL=https://api.invalid STREAMOLOGY_APP_TOKEN=smoke-placeholder \
	  TOKEN_SIGNING_KEY=smoke-signing-key-smoke-signing-key; \
	export VIEWER_USERS="[{\"username\":\"viewer\",\"password_hash\":\"$$(echo smoke-pass | $(BIN) hash-password 2>/dev/null)\"}]"; \
	$(BIN) serve >/dev/null 2>&1 & pid=$$!; trap 'kill $$pid 2>/dev/null' EXIT; \
	for i in 1 2 3 4 5 6 7 8 9 10; do curl -fsS http://$(SMOKE_ADDR)/healthz >/dev/null 2>&1 && break; sleep 0.3; done; \
	h=$$(curl -s -o /dev/null -w '%{http_code}' http://$(SMOKE_ADDR)/healthz); \
	u=$$(curl -s -o /dev/null -w '%{http_code}' http://$(SMOKE_ADDR)/streams); \
	l=$$(curl -s -o /dev/null -w '%{http_code}' -X POST -d '{"username":"viewer","password":"x"}' http://$(SMOKE_ADDR)/auth/login); \
	t=$$(curl -s -X POST -d '{"username":"viewer","password":"smoke-pass"}' http://$(SMOKE_ADDR)/auth/login | grep -c '"token"'); \
	if [ "$$h $$u $$l $$t" = "200 401 401 1" ]; then \
	  echo '{"component":"proxy/selfhosted-go","target":"smoke","status":"passed","detail":"healthz=200 unauth=401 badlogin=401 login=token"}'; \
	else echo "{\"component\":\"proxy/selfhosted-go\",\"target\":\"smoke\",\"status\":\"failed\",\"detail\":\"$$h $$u $$l $$t\"}"; exit 1; fi
