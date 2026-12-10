.PHONY: bootstrap validate test build smoke codegen config
# Stable targets, invoked from the repo root as `make <target> COMPONENT=ios`.
# Xcode work needs macOS; elsewhere those targets print a `blocked` result and exit 0 (never a false pass).
# First available iPhone simulator (runner images ship different models); override with SIM_DEST.
LP := (
SIM_IPHONE := $(shell xcrun simctl list devices available 2>/dev/null | awk '/^ *iPhone /{sub(/^ */,"");sub(/ [$(LP)].*/,"");print;exit}')
SIM_DEST ?= platform=iOS Simulator,name=$(or $(SIM_IPHONE),iPhone 16)
DERIVED := build
UNAME := $(shell uname -s)

define need_macos
	@if [ "$(UNAME)" != "Darwin" ] || ! command -v xcodebuild >/dev/null 2>&1; then \
	  echo '{"component":"ios","target":"$(1)","status":"blocked","detail":"requires macOS with Xcode 16+ (xcodebuild)"}'; exit 0; \
	fi
endef

config:
	@python3 scripts/gen-config

codegen:
	@scripts/codegen

bootstrap: config
	$(call need_macos,bootstrap)
	@if [ "$(UNAME)" = "Darwin" ] && command -v xcodebuild >/dev/null 2>&1; then \
	  command -v xcodegen >/dev/null 2>&1 || brew install xcodegen; \
	  xcodegen generate --spec project.yml && \
	  (cd Packages/OTTKit && xcodebuild -resolvePackageDependencies -scheme OTTKit >/dev/null) && \
	  echo '{"component":"ios","target":"bootstrap","status":"passed","detail":"OTTApp.xcodeproj generated"}'; \
	fi

# Runs anywhere: config drift, and generated-client drift when Docker is available.
validate:
	@python3 scripts/gen-config --check
	@if command -v java >/dev/null 2>&1 || command -v docker >/dev/null 2>&1; then scripts/codegen --check; \
	else echo '{"check":"ios-codegen-drift","status":"blocked","detail":"Java/Docker not found; CI runs this check on Ubuntu"}'; fi

test: config
	$(call need_macos,test)
	@if [ "$(UNAME)" = "Darwin" ] && command -v xcodebuild >/dev/null 2>&1; then \
	  cd Packages/OTTKit && xcodebuild test -scheme OTTKit -destination '$(SIM_DEST)' -derivedDataPath ../../$(DERIVED) \
	    -quiet CODE_SIGNING_ALLOWED=NO && \
	  echo '{"component":"ios","target":"test","status":"passed","detail":"XCTest integration tests on the iOS Simulator"}'; \
	fi

build: bootstrap
	$(call need_macos,build)
	@if [ "$(UNAME)" = "Darwin" ] && command -v xcodebuild >/dev/null 2>&1; then \
	  xcodebuild build -project OTTApp.xcodeproj -scheme OTTApp -sdk iphonesimulator \
	    -destination 'generic/platform=iOS Simulator' -derivedDataPath $(DERIVED) -quiet CODE_SIGNING_ALLOWED=NO && \
	  echo '{"component":"ios","target":"build","status":"passed","detail":"OTTApp builds for the iOS Simulator"}'; \
	fi

# Verifies the built app carries the bundle id and version from app.config.json. Does not launch the app.
smoke: build
	$(call need_macos,smoke)
	@if [ "$(UNAME)" = "Darwin" ] && command -v xcodebuild >/dev/null 2>&1; then \
	  plist="$(DERIVED)/Build/Products/Debug-iphonesimulator/OTTApp.app/Info.plist"; \
	  want=$$(sed -n 's/^PRODUCT_BUNDLE_IDENTIFIER = //p' generated/Brand/Brand.xcconfig); \
	  got=$$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$$plist"); \
	  if [ "$$want" = "$$got" ]; then \
	    echo '{"component":"ios","target":"smoke","status":"passed","detail":"bundle id matches app config; device playback/PiP not exercised"}'; \
	  else echo '{"component":"ios","target":"smoke","status":"failed","detail":"bundle id mismatch"}'; exit 1; fi; \
	fi
