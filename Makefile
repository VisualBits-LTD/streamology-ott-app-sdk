.PHONY: bootstrap validate test build smoke doctor
# Stable targets shared by agents and CI. Each delegates to every component that has
# its own Makefile; components without one report "blocked" (foundation stage) rather than failing.
# Limit with: make test COMPONENT=roku
COMPONENTS := roku android androidtv-firetv tvos ios proxy/cloudflare-worker proxy/selfhosted-go
SELECTED := $(if $(COMPONENT),$(COMPONENT),$(COMPONENTS))

define delegate
	@for c in $(SELECTED); do \
	  if [ -f $$c/Makefile ]; then \
	    echo "== $(1): $$c"; $(MAKE) -C $$c $(1) || exit 1; \
	  else \
	    echo '{"component":"'$$c'","target":"$(1)","status":"blocked","detail":"no Makefile yet (stub component)"}'; \
	  fi; \
	done
endef

doctor:
	@python3 scripts/doctor $(COMPONENT)

bootstrap:
	$(call delegate,bootstrap)

validate:
	@python3 scripts/validate
	$(call delegate,validate)

test:
	$(call delegate,test)

build:
	$(call delegate,build)

smoke:
	$(call delegate,smoke)
