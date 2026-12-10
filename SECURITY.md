# Security policy

## Reporting a vulnerability
Please report privately through GitHub's "Report a vulnerability" (Security tab) on this repository. Do not open a public issue. We aim to acknowledge reports within 5 business days.

## Design rules
- The Console app token lives only in the proxy (secret/env). It must never appear in an app, config, fixture, log or response.
- Viewer passwords are stored only as hashes.
- HTTPS only. The proxy is GET-only and allow-listed.
- Samples use placeholders only. If you find a real credential in this repository, report it immediately.
