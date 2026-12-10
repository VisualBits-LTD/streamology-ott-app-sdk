# androidtv-firetv: stable targets bootstrap | validate | test | build | smoke (called from the root Makefile).
# Needs JDK 17 (set JAVA_HOME if your default java is newer than 24). :app additionally needs the Android SDK
# (ANDROID_HOME / ANDROID_SDK_ROOT / local.properties sdk.dir); without it `build` reports "blocked".
GRADLE := ./gradlew --no-daemon --console=plain
NICE := nice -n 19

.PHONY: bootstrap validate test build smoke codegen config

bootstrap:
	@tools/java-check.sh
	@$(NICE) $(GRADLE) --version | grep -E '^(Gradle|Kotlin|JVM)' || { echo '{"component":"androidtv-firetv","target":"bootstrap","status":"fail"}'; exit 1; }
	@echo '{"component":"androidtv-firetv","target":"bootstrap","status":"pass"}'

# Regenerate committed outputs (run after changing the contract or app.config.json).
codegen:
	@tools/codegen.sh
config:
	@python3 tools/gen-config.py

validate:
	@python3 tools/gen-config.py --check
	@tools/codegen.sh --check
	@echo '{"component":"androidtv-firetv","target":"validate","status":"pass"}'

test:
	@tools/java-check.sh >/dev/null || { tools/java-check.sh; exit 1; }
	@$(NICE) $(GRADLE) :sdk:test
	@echo '{"component":"androidtv-firetv","target":"test","status":"pass","detail":"JVM integration tests (MockWebServer + fixtures/mock-proxy)"}'

build:
	@tools/java-check.sh >/dev/null || { tools/java-check.sh; exit 1; }
	@if [ -n "$$ANDROID_HOME$$ANDROID_SDK_ROOT" ] || grep -qs '^sdk.dir=' local.properties; then \
	  $(NICE) $(GRADLE) :sdk:assemble :app:assembleDebug && \
	  echo '{"component":"androidtv-firetv","target":"build","status":"pass","detail":"app/build/outputs/apk/debug"}'; \
	else \
	  $(NICE) $(GRADLE) :sdk:assemble && \
	  echo '{"component":"androidtv-firetv","target":"build","status":"blocked","detail":"no Android SDK: :sdk built, :app assembleDebug not run"}'; \
	fi

# Fast end-to-end check of login, tag-filtered list and playback-URL parsing against fixtures; device checks stay blocked.
smoke:
	@tools/java-check.sh >/dev/null || { tools/java-check.sh; exit 1; }
	@$(NICE) $(GRADLE) :sdk:test --tests '*loginReturnsViewerToken*' --tests '*clipListSendsTagFilter*' --tests '*streamDetailExposesPlaybackUrl*'
	@echo '{"component":"androidtv-firetv","target":"smoke","status":"pass","detail":"fixture smoke only"}'
	@echo '{"component":"androidtv-firetv","check":"device-checklist","status":"blocked","detail":"requires a real Android TV / Fire OS device; see AGENTS.md"}'
