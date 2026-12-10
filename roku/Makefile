# Roku component. Stable targets: bootstrap | validate | test | build | smoke
# Each target prints one JSON line per check: passed | failed | blocked.
# Device steps (test, smoke) report blocked unless ROKU_HOST and ROKU_PASSWORD are set.
# APP_CONFIG=<path> selects the app config (default: ../examples/config/roku.app.config.json).
.PHONY: bootstrap validate test build smoke clean

NODE ?= node

bootstrap:
	@npm install --no-audit --no-fund --loglevel=error
	@$(NODE) scripts/prereqs.js

validate:
	@REPORT_TARGET=validate $(NODE) scripts/generate-config.js
	@REPORT_TARGET=validate $(NODE) scripts/check-contract.js
	@$(NODE) scripts/bsc.js validate lint-compile bsconfig.json --noEmit

# Compiles the Rooibos build, runs it in the Node simulator (logic only), then on a device if one is
# configured. Only the device check counts as the device run.
test:
	@REPORT_TARGET=test $(NODE) scripts/generate-config.js
	@$(NODE) scripts/bsc.js test compile-tests bsconfig.test.json
	@REPORT_TARGET=test $(NODE) scripts/stage-package.js build/test-stage build/test.zip
	@$(NODE) scripts/emulator.js build/test.zip
	@$(NODE) scripts/device.js test build/test.zip

build:
	@REPORT_TARGET=build $(NODE) scripts/generate-config.js
	@$(NODE) scripts/bsc.js build compile bsconfig.json
	@REPORT_TARGET=build $(NODE) scripts/stage-package.js build/stage build/app.zip

smoke: build
	@$(NODE) scripts/device.js smoke build/app.zip

clean:
	@rm -rf build
