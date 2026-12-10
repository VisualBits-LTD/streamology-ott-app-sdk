# Stable targets (bootstrap | validate | test | build | smoke), called from the root Makefile or
# directly: make -C android test. Each prints machine-readable JSON lines; "blocked" means a
# prerequisite is missing (never "passed"). Needs JDK 17-21 on PATH or JAVA_HOME.
.PHONY: bootstrap validate test build smoke codegen config

GRADLE := ./gradlew --no-daemon --console=plain
PY := python3

JAVA_MAJOR := $(shell java -version 2>&1 | sed -n '1s/[^"]*"\([0-9]*\).*/\1/p')
JAVA_OK := $(shell [ -n "$(JAVA_MAJOR)" ] && [ "$(JAVA_MAJOR)" -ge 17 ] && [ "$(JAVA_MAJOR)" -le 21 ] && echo yes)
SDK_OK := $(shell [ -n "$$ANDROID_HOME$$ANDROID_SDK_ROOT" ] || grep -qs '^sdk.dir=' local.properties && echo yes)

blocked = @echo '{"component":"android","target":"$(1)","status":"blocked","detail":"$(2)"}'
NO_JAVA = need JDK 17-21 (found '$(JAVA_MAJOR)'); set JAVA_HOME

ifeq ($(JAVA_OK),yes)

bootstrap:
	@$(GRADLE) --version >/dev/null
	@$(PY) scripts/gen-config.py --check >/dev/null
	@echo '{"component":"android","target":"bootstrap","status":"pass","detail":"gradle wrapper and config ok; Android SDK is only needed for make build"}'

validate:
	@$(PY) scripts/gen-config.py --check
	@scripts/codegen --check
	@$(GRADLE) -q :generated:compileKotlin :client:compileKotlin
	@echo '{"component":"android","target":"validate","status":"pass"}'

test:
	@$(GRADLE) :client:test
	@echo '{"component":"android","target":"test","status":"pass","detail":"JVM integration tests (MockWebServer + fixtures/mock-proxy); no emulator"}'

ifeq ($(SDK_OK),yes)
build:
	@$(GRADLE) :app:assembleDebug
	@echo '{"component":"android","target":"build","status":"pass","detail":"app/build/outputs/apk/debug/*.apk (unsigned debug build; signing is never done in CI)"}'
else
build:
	$(call blocked,build,Android SDK not found: set ANDROID_HOME or sdk.dir in android/local.properties (platform android-35 and build-tools 35.0.0))
endif

# Smoke = the happy path against the mock proxy: login, tag-filtered clip list, stream playback URL.
smoke:
	@$(GRADLE) :client:test --tests '*login_exchanges*' --tests '*clipList_tagFilter*' --tests '*streamDetail_parsesPlaybackUrl*'
	@echo '{"component":"android","target":"smoke","status":"pass","detail":"mock proxy happy path; real-device playback is NOT covered and stays blocked until run on a device"}'

else

bootstrap validate test build smoke:
	$(call blocked,$@,$(NO_JAVA))

endif

codegen:
	@scripts/codegen

config:
	@$(PY) scripts/gen-config.py $(if $(CONFIG),--config $(CONFIG))
