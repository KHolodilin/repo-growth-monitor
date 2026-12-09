# Mock-login fixtures

Catalog subset for ITs that only need `demo_mock_login` (plus `demo_seed_config` DDL).
Point `demo-seed.fixtures-dir` at this directory; the loader applies every `*.sql` here in
filename order (no hardcoded script names in Java).
