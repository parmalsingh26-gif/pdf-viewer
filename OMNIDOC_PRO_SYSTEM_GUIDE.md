# OmniDoc Pro - Complete System Guide (AI/Dev Handover)

Ye document is project ka full technical map hai. Iska goal hai ki koi bhi dusra AI ya developer bina context lose kiye turant samajh jaye:

- project me kya-kya bana hua hai,
- kis module ka kya kaam hai,
- data/UI flow kaise chal raha hai,
- aur kis file/module me change karne se kya impact hoga.

---

## 1) High-Level Vision

`OmniDoc Pro` ek native Android app foundation hai jo multi-format document viewing/editing/search/annotation ke liye build ho raha hai.

Current codebase me:

- modular Clean Architecture (MVVM style) scaffold ready hai,
- Compose UI shell ready hai,
- reader + search + annotation ka working vertical slice bana hua hai,
- native C++ render bridge ka integration entry ready hai,
- Room-based annotation persistence start ho chuki hai.

---

## 2) Module Map (Kya hai, kyu hai)

### `app`
- App entry point (`Application`, `MainActivity`, navigation host).
- Feature screens ko route karta hai (`home` -> `reader/{docId}`).

### `core:model`
- Shared pure models (`DocumentFile`, `DocumentFormat`).

### `core:domain`
- Contracts/interfaces:
  - `DocumentRepository`
  - `AnnotationRepository`
- Domain models:
  - `SearchResult`
  - `DocumentSession`
  - `TocItem`
  - `InkStrokeRecord`

### `core:data`
- Actual implementations:
  - `InMemoryDocumentRepository` (demo/session/search data)
  - `RoomAnnotationRepository` (annotation save/load)
- DI modules:
  - `DataModule`
  - `DatabaseModule`
- Local DB:
  - `OmniDocDatabase`
  - `InkStrokeDao`
  - `InkStrokeEntity`

### `core:ui`
- Shared Compose scaffold (`OmniDocScaffold`).

### `core:native`
- JNI + C++ bridge:
  - `NativeRenderBridge`
  - `renderer.cpp`
  - `CMakeLists.txt`

### `feature:home`
- Recent docs listing + open-document trigger.

### `feature:reader`
- Reader main UI:
  - page thumbnail rail
  - TOC rail
  - zoom gestures
  - search overlay integration
  - annotation overlay integration
- `ReaderViewModel` document session state drive karta hai.

### `feature:search`
- `SearchViewModel` + `SearchOverlay`.
- Query -> results -> next/previous result selection.

### `feature:annotation`
- Annotation models + drawing overlay + `AnnotationViewModel`.
- Strokes commit hoke Room me persist hote hain.

### `feature:billing`
- Billing/ad policy placeholders (`freePageLimitBeforeAd`, SKU).

### `feature:cloud`
- Cloud provider enum placeholders.

---

## 3) End-to-End Runtime Flow

## App launch flow
1. `OmniDocApplication` boot hota hai (Hilt init).
2. `MainActivity` Compose content set karti hai.
3. `OmniDocNavHost` start destination `home` load karta hai.

## Home -> Reader flow
1. `HomeScreen` docs show karta hai (`HomeViewModel` via `DocumentRepository.observeRecentDocuments()`).
2. User doc click karta hai.
3. Navigation route: `reader/{docId}`.
4. `ReaderScreen(docId=...)` open hoti hai.

## Reader session flow
1. `ReaderScreen` `ReaderViewModel.bindDocument(docId)` call karta hai.
2. `ReaderViewModel` `DocumentRepository.observeDocumentSession(docId)` subscribe karta hai.
3. UI state update hoti hai:
   - `currentPage`
   - `totalPages`
   - `tableOfContents`
   - `pagePreviewLabels`
4. Page rail / TOC click -> `jumpToPage` / `jumpToToc`.

## Search flow
1. Search bar me query type hoti hai.
2. `SearchViewModel.onQueryChanged(docId, query)` run hota hai.
3. Repository se results aate hain.
4. `nextResult` / `previousResult` selected `SearchResult` return karta hai.
5. Reader us page par jump karta hai (`readerViewModel.jumpToPage(result.page)`).

## Annotation flow
1. `AnnotationOverlay` drag events se stroke generate karta hai.
2. Stroke commit callback `ReaderScreen` me aata hai.
3. `AnnotationViewModel.saveStroke(...)` call hota hai.
4. `RoomAnnotationRepository` -> `InkStrokeDao.insert()`.
5. `observePage(documentId, page)` ke through persisted strokes UI me reload hote hain.

---

## 4) File-to-Feature Index (Quick lookup)

### Entry and navigation
- `app/src/main/java/com/omnidoc/pro/OmniDocApplication.kt`
- `app/src/main/java/com/omnidoc/pro/MainActivity.kt`
- `app/src/main/java/com/omnidoc/pro/navigation/OmniDocNavHost.kt`

### Home
- `feature/home/src/main/java/com/omnidoc/feature/home/HomeScreen.kt`
- `feature/home/src/main/java/com/omnidoc/feature/home/HomeViewModel.kt`

### Reader
- `feature/reader/src/main/java/com/omnidoc/feature/reader/ReaderScreen.kt`
- `feature/reader/src/main/java/com/omnidoc/feature/reader/ReaderViewModel.kt`

### Search
- `feature/search/src/main/java/com/omnidoc/feature/search/SearchOverlay.kt`
- `feature/search/src/main/java/com/omnidoc/feature/search/SearchViewModel.kt`
- `feature/search/src/main/java/com/omnidoc/feature/search/SearchController.kt`

### Annotation
- `feature/annotation/src/main/java/com/omnidoc/feature/annotation/AnnotationModels.kt`
- `feature/annotation/src/main/java/com/omnidoc/feature/annotation/AnnotationOverlay.kt`
- `feature/annotation/src/main/java/com/omnidoc/feature/annotation/AnnotationViewModel.kt`

### Domain/Data
- `core/domain/src/main/java/com/omnidoc/core/domain/DocumentRepository.kt`
- `core/domain/src/main/java/com/omnidoc/core/domain/AnnotationRepository.kt`
- `core/data/src/main/java/com/omnidoc/core/data/InMemoryDocumentRepository.kt`
- `core/data/src/main/java/com/omnidoc/core/data/RoomAnnotationRepository.kt`
- `core/data/src/main/java/com/omnidoc/core/data/di/DataModule.kt`
- `core/data/src/main/java/com/omnidoc/core/data/di/DatabaseModule.kt`
- `core/data/src/main/java/com/omnidoc/core/data/local/OmniDocDatabase.kt`
- `core/data/src/main/java/com/omnidoc/core/data/local/InkStrokeDao.kt`
- `core/data/src/main/java/com/omnidoc/core/data/local/InkStrokeEntity.kt`

### Native bridge
- `core/native/src/main/java/com/omnidoc/core/nativebridge/NativeRenderBridge.kt`
- `core/native/src/main/cpp/renderer.cpp`
- `core/native/src/main/cpp/CMakeLists.txt`

---

## 5) “Kaha change karne se kya hoga” (Impact Guide)

## A) Agar aap document list source change karte ho
- File: `InMemoryDocumentRepository`
- Effect:
  - Home screen docs instantly change.
  - Reader me page count/session defaults ka behavior change ho sakta hai.

## B) Agar aap `DocumentSession` structure change karte ho
- Files:
  - `core/domain/.../DocumentRepository.kt`
  - `feature/reader/.../ReaderViewModel.kt`
  - `feature/reader/.../ReaderScreen.kt`
- Effect:
  - Reader UI state mapping break/shift ho sakti hai.
  - TOC, page rail, current page label par direct impact.

## C) Agar search repository logic change hota hai
- Primary file: `InMemoryDocumentRepository.search(...)`
- Effect:
  - SearchOverlay result count change.
  - next/previous navigation page jumps change.

## D) Agar `SearchViewModel` next/prev logic change hota hai
- File: `feature/search/.../SearchViewModel.kt`
- Effect:
  - Reader me query navigation behavior (looping, selected index, jump page) change.

## E) Agar annotation stroke model change hota hai
- Files:
  - `feature/annotation/AnnotationModels.kt`
  - `feature/reader/ReaderScreen.kt` mapping helpers
  - `core/domain/AnnotationRepository.kt`
- Effect:
  - Stroke serialization/deserialization break ho sakti hai.
  - Purane DB strokes parse fail kar sakte hain.

## F) Agar Room schema change karte ho
- Files:
  - `InkStrokeEntity`, `OmniDocDatabase`, DAO
- Effect:
  - Migration required ho jayegi (version bump + migration strategy).
  - Agar migration nahi diya to app crash/DB reset risk.

## G) Agar Hilt DI bindings change karte ho
- Files: `DataModule`, `DatabaseModule`
- Effect:
  - App startup pe dependency resolution fail ho sakta hai.
  - ViewModels instantiate nahi honge.

## H) Agar reader gestures change karte ho
- File: `feature/reader/ReaderScreen.kt`
- Effect:
  - Zoom/pan UX direct impact.
  - Annotation input conflict risk (gesture priority issue).

## I) Agar native bridge signatures change karte ho
- Files:
  - `NativeRenderBridge.kt`
  - `renderer.cpp`
- Effect:
  - JNI mismatch se runtime crash (`UnsatisfiedLinkError`/signature mismatch).

---

## 6) Current Known Gaps (Intentional / Next phase)

Ye sab placeholders ya partial hain (full production nahi):

- Real renderer (PDFium/Skia) अभी integrated nahi.
- Multi-format parsing/editing engine अभी stub level pe.
- OCR pipeline अभी add nahi.
- Cloud SDK auth/sync अभी placeholder.
- Billing + ad runtime integration अभी policy-only stage.
- Security/DRM अभी define hona baaki.

---

## 7) Recommended Next Implementation Order

1. Reader rendering core:
   - native page bitmap pipeline
   - page cache + prefetch
2. Reader modes:
   - single / continuous / two-page
3. Search upgrade:
   - indexed text layer
   - result highlight overlay
4. Annotation upgrade:
   - tool palette, undo/redo, object model
5. OCR:
   - on-device extraction + indexing
6. Monetization:
   - real ad placement + billing unlock
7. Cloud + security:
   - provider OAuth + secure storage + encrypted metadata

---

## 8) AI Agent Instructions (If another AI continues)

- Always start from:
  - `settings.gradle.kts` (module graph)
  - `app/navigation/OmniDocNavHost.kt` (entry flows)
  - `feature/reader/ReaderScreen.kt` + `ReaderViewModel.kt` (core UX)
  - `core/domain` contracts
- Contract first approach follow karo:
  - pehle `core/domain` interface/model update,
  - phir `core/data` impl,
  - phir `feature` ViewModel/UI.
- Annotation format change karte waqt backward compatibility socho.
- JNI methods me Kotlin/C++ signatures sync rakhna compulsory hai.

---

## 9) Build/CI Status Notes

- CI file available: `.github/workflows/android-ci.yml`
- Unit test baseline available.
- Environment me Gradle wrapper generation issue aa sakta hai (host networking/IP limitation), to local machine pe Android Studio se wrapper regenerate karna pad sakta hai.

---

## 10) Short Summary

Current repo ek **strong modular base** hai jisme:

- Home -> Reader navigation,
- session-driven Reader UI,
- search-to-page jump,
- persisted freehand annotations,
- Room + Hilt + Compose + JNI hooks

already functional pattern me laid out hain.  
Ab next phases me real renderer, OCR, multi-format editing, billing/cloud/security integrate karke isse full production-grade OmniDoc Pro banaya jayega.
