# kmpy-httpx2

Kotlin Multiplatform transliteration scaffold for [httpx2 `v2.18.0`][upstream].

- **Upstream archive**: `httpx2-2.18.0.tar.gz`
- **SHA-256**: `a979cb9e0b67d5de238b5abb039f5342c2501fd2d09772843947ebe7bc699601`
- **License**: `BSD-3-Clause`
- **Kotlin namespace**: `io.github.kotlinmania.httpx2`
- **Package source root**: `tmp/httpx2-2.18.0/httpx2/` (31 package `.py` modules)
- **Upstream source inventory (excl. tests/docs)**: 31 `.py`
- **Sibling `kmpy-*` dependencies**: `kmpy-anyio`, `kmpy-httpcore2`, `kmpy-idna`, `kmpy-truststore`, `kmpy-typing-extensions`

## Transliteration & Verification

```sh
./scripts/regenerate-python.sh
./scripts/regenerate-python.sh --check
./gradlew test
./gradlew build
```

[upstream]: https://github.com/pydantic/httpx2
