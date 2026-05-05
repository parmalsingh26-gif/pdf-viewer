# OmniDoc Pro

Native Android document platform built with Kotlin + Jetpack Compose + Clean Architecture (MVVM) and modularized by feature.

## Modules

- `app`: entry point, DI bootstrap, app navigation.
- `core:model`: shared domain entities.
- `core:domain`: repository contracts and use-case primitives.
- `core:data`: repository implementations and data bindings.
- `core:ui`: shared Compose UI primitives.
- `core:native`: C++ render bridge and JNI bindings.
- `feature:home`: document browser.
- `feature:reader`: high-performance reader shell and gesture surface.
- `feature:search`: full-text search orchestrator contract.
- `feature:annotation`: annotation primitives.
- `feature:billing`: ad/paywall policies.
- `feature:cloud`: cloud provider integrations contracts.

## Current implementation status

This repository contains a production-style foundation and runnable baseline app architecture, including:

- Compose-first app shell with feature navigation.
- Native C++ bridge surface prepared for ARM/x86 optimized rendering implementation.
- MVVM + Hilt dependency graph.
- Search/annotation/billing/cloud extension points and models.
- CI pipeline and baseline unit testing setup.

## Production hardening roadmap

To fully satisfy all high-end requirements (OCR, multi-format editing fidelity, 90/120fps vector annotation pipeline, form filling/signatures, DRM, enterprise cloud sync, strict startup/memory SLAs), implement in phases:

1. Rendering core: integrate PDFium + Skia + tiled renderer + paging cache.
2. Multi-format engine: document adapters for DOCX/XLSX/PPTX/EPUB/MOBI/ODF/TXT/image and unified layout model.
3. Editing stack: incremental object graph edits + PDF object writer + Office lightweight mutator.
4. OCR/AI stack: ML Kit OCR on-device indexer + optional Gemini summarization.
5. Perf pass: startup profiles, baseline profiles, macrobenchmarks, memory budget enforcement.
6. Monetization: native ads + BillingClient paywall unlock.
7. Security/cloud/print: encrypted local store, password/DRM interfaces, provider SDK integrations.

## Build

```bash
./gradlew :app:assembleDebug
./gradlew test
```
