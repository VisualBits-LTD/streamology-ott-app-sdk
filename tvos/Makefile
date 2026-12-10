.PHONY: bootstrap validate test build smoke config

# Stable targets (invoked by the root Makefile or directly). Off macOS the Xcode-dependent steps
# print a JSON `blocked` status and exit 0, matching the repo convention (never a false pass).
SIM_NAME ?= Apple TV
DEST := platform=tvOS Simulator,name=$(SIM_NAME)
PROJECT := StreamologyTV.xcodeproj
XCB := xcodebuild -project $(PROJECT) -scheme StreamologyTV -destination '$(DEST)' \
	-derivedDataPath build -skipPackagePluginValidation -skipMacroValidation CODE_SIGNING_ALLOWED=NO
OS := $(shell uname -s)

define need_macos
	@if [ "$(OS)" != "Darwin" ]; then \
	  echo '{"component":"tvos","target":"$(1)","status":"blocked","detail":"requires macOS with Xcode 16+ (run on a Mac or a GitHub macos runner)"}'; exit 0; fi
endef

# Template pipeline step: app.config.json -> App/Generated/BrandConfig.swift + Config/Brand.xcconfig.
config:
	@python3 scripts/generate-config

bootstrap: config
	$(call need_macos,bootstrap)
	@if [ "$(OS)" = "Darwin" ]; then \
	  command -v xcodegen >/dev/null || brew install xcodegen; \
	  xcodegen generate --spec project.yml && \
	  xcodebuild -resolvePackageDependencies -project $(PROJECT) -scheme StreamologyTV -skipPackagePluginValidation; fi

# Portable checks run everywhere; Xcode project generation is verified on macOS only.
validate:
	@python3 scripts/generate-config --check
	@cmp -s ../contract/openapi.yaml Packages/StreamologyAPI/Sources/StreamologyAPI/openapi.yaml \
	  && echo '{"check":"tvos-contract-sync","status":"pass","detail":""}' \
	  || { echo '{"check":"tvos-contract-sync","status":"fail","detail":"run: make sync-contract"}'; exit 1; }
	@! grep -rEn '/api/v1' App Tests Packages/StreamologyAPI/Sources/StreamologyAPI/*.swift project.yml \
	  && echo '{"check":"tvos-v2-only","status":"pass","detail":""}'
	$(call need_macos,validate)
	@if [ "$(OS)" = "Darwin" ]; then xcodegen generate --spec project.yml && echo '{"check":"tvos-xcodegen","status":"pass","detail":""}'; fi

.PHONY: sync-contract
sync-contract:
	cp ../contract/openapi.yaml Packages/StreamologyAPI/Sources/StreamologyAPI/openapi.yaml

test: config
	$(call need_macos,test)
	@if [ "$(OS)" = "Darwin" ]; then \
	  [ -d $(PROJECT) ] || $(MAKE) bootstrap; \
	  $(XCB) test; fi

build: config
	$(call need_macos,build)
	@if [ "$(OS)" = "Darwin" ]; then \
	  [ -d $(PROJECT) ] || $(MAKE) bootstrap; \
	  $(XCB) build; fi

# Smoke: install and launch the built app on the Simulator, confirm it stays running, then stop it.
smoke: build
	$(call need_macos,smoke)
	@if [ "$(OS)" = "Darwin" ]; then \
	  APP=$$(find build/Build/Products -name '*.app' -maxdepth 3 | head -1); \
	  BID=$$(sed -n 's/^APP_BUNDLE_ID = //p' Config/Brand.xcconfig); \
	  xcrun simctl boot "$(SIM_NAME)" 2>/dev/null || true; \
	  xcrun simctl bootstatus "$(SIM_NAME)" -b >/dev/null && \
	  xcrun simctl install "$(SIM_NAME)" "$$APP" && \
	  xcrun simctl launch "$(SIM_NAME)" "$$BID" && sleep 3 && \
	  xcrun simctl terminate "$(SIM_NAME)" "$$BID" && \
	  echo '{"component":"tvos","target":"smoke","status":"pass","detail":"launched on Simulator (no remote/focus or decode proof)"}'; fi
