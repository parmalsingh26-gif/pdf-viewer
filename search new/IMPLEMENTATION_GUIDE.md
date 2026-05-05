# OmniDoc Pro — Complete Implementation Guide
## Search Highlight Fix + 5 Extra Features

---

## PART 1 — Teen Files Ka Structure

```
ViewerModels.kt   ← Data classes: SearchMatch, Bookmark, NightMode, ViewerState, ViewerIntent
ViewerViewModel.kt ← Business logic: search, file load, bookmarks
ViewerScreen.kt   ← UI: PDFView + Canvas highlight overlay + features
```

---

## PART 2 — Search Highlight System (Poora Fix)

### Problem ki jad kya thi?

```kotlin
// ❌ GALAT tha — 3 problems:
results.add(page)   // 1. Same page multiple baar add hota tha
idx += 1            // 2. Sirf 1 aage badhta tha (slow + duplicate matches)
                    // 3. Koi bounding box nahi tha → highlight impossible
```

### Fix A — Deduplication

```kotlin
// ✅ SAHI — Full query length se aage badhao
pos += lowerQ.length
// "hello" dhundha → 5 chars aage jaao, 1 nahi
// "cat" 3 baar tha ek line mein → 3 alag SearchMatch objects banenge
```

### Fix B — SearchMatch Data Class

```kotlin
data class SearchMatch(
    val page       : Int,    // konsa page (0-indexed)
    val lineIndex  : Int,    // page ki konsi line
    val charOffset : Int,    // line mein konsa character
    val queryLength: Int,    // kitna long match
    val bounds     : RectF   // 0.0 to 1.0 normalized coordinates
)
```

### Fix C — Accurate Bounding Box (computeBounds function)

```
Page ka text split hota hai '\n' se → lines milti hain

Vertical position:
  top    = lineIndex / totalLines       → 0.0 to 1.0
  bottom = (lineIndex + 1) / totalLines

Horizontal position:
  left   = charOffset / lineLength      → 0.0 to 1.0
  right  = (charOffset + queryLen) / lineLength
```

Real screen pixels mein convert kaise hote hain:
```kotlin
val left   = match.bounds.left   * pdfViewWidth   // float
val top    = match.bounds.top    * pdfViewHeight
val right  = match.bounds.right  * pdfViewWidth
val bottom = match.bounds.bottom * pdfViewHeight
```

---

## PART 3 — Highlight Colour System (3 Tiers)

```
TIER 1 — Active match (abhi selected wala)
  Color: #FFD600 (bright yellow)
  Alpha: 90%
  Extra: 2px dark amber border bhi draw hota hai
  → User ko instantly dikhe ki "ye wala match abhi selected hai"

TIER 2 — Same page ke baaki matches
  Color: #FF7A00 (orange)
  Alpha: 50%
  → User ko pata chale "is page pe aur bhi matches hain"

TIER 3 — Doosre pages ke matches
  → Screen pe koi highlight nahi
  → Bottom bar mein blue badge dikhta hai: "+8 on other pages"
  → Navigate (↑↓) karo toh automatically usi page pe jump karta hai
```

---

## PART 4 — ViewerScreen mein highlight kaise kaam karta hai

```
AndroidView(PDFView) — actual PDF render karta hai
    ↓ (on top)
Compose Canvas — ek transparent layer jo PDFView ke upar draw karta hai
    ↓
drawHighlight() — har SearchMatch ke liye ek rectangle draw karta hai
    ↓ coordinates
match.bounds (0-1 normalized) × pdfW/pdfH = actual screen pixels
```

### Canvas code samajhna

```kotlin
// ViewerScreen.kt mein yeh block hai:
if (pdfW > 0f && pdfH > 0f && state.searchResults.isNotEmpty()) {
    val pageMatches = state.currentPageMatches  // sirf current page ke matches

    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        pageMatches.forEach { match ->
            val isActive = state.searchResults.indexOf(match) == state.currentMatchIndex
            drawHighlight(match, pdfW, pdfH, isActive)  // YELLOW ya ORANGE
        }
    }
}
```

### pdfW aur pdfH kahan se aate hain?

```kotlin
// AndroidView ke andar, pdfView.post{} mein capture hota hai:
pdfView.post {
    pdfW = pdfView.width.toFloat()   // actual rendered width in pixels
    pdfH = pdfView.height.toFloat()  // actual rendered height in pixels
}
```

---

## PART 5 — File Kaise Add Karein (Step by Step)

### Step 1: ViewerModels.kt add karo
Ye file copy karo project mein, isme hain:
- `SearchMatch` data class
- `Bookmark` data class
- `NightMode` enum
- `ViewerState` (updated, naye fields ke saath)
- `ViewerIntent` (naye intents ke saath)

### Step 2: ViewerViewModel.kt replace karo
Purani file ki jagah ye copy karo.
Koi existing logic nahi toota — sirf additions hain.

### Step 3: ViewerScreen.kt replace karo
Purani file ki jagah ye copy karo.

### Step 4: Imports check karo
Ye dependencies `build.gradle` mein already honi chahiye:
```groovy
implementation "androidx.lifecycle:lifecycle-runtime-compose:2.7.0"
implementation "com.github.barteksc:android-pdf-viewer:3.2.0-beta.1"
implementation "com.tom_roush:pdfbox-android:2.0.27.0"
```

---

## PART 6 — 5 Extra Features jo Add Kiye

### Feature 1 — Night Mode (3 modes)
**Kaise kaam karta hai:** PDFView ka `setLayerType()` use karke hardware canvas pe ColorMatrixColorFilter lagata hai.

| Mode | Effect |
|------|--------|
| OFF  | Normal |
| SEPIA | Warm brownish tone (reading friendly) |
| DARK | Inverted colors (true dark mode) |

Toggle: TopAppBar mein sun/palette/moon icon se cycle karo.

---

### Feature 2 — Bookmarks
- Current page pe bookmark add karo (dialog se label dono)
- Horizontal strip mein sab bookmarks chips ki tarah dikhte hain
- Chip tap karo → usi page pe jump
- X tap karo → bookmark remove
- Ek page pe ek hi bookmark hota hai (duplicate nahi)

---

### Feature 3 — Other-page match badge
- Agar search results doosre pages pe bhi hain, bottom-left mein blue badge dikhta hai
- "+8 on other pages" jaisa
- Next/Prev navigate karo → automatically usi page pe jump hota hai

---

### Feature 4 — Auto page jump on match navigation
```kotlin
private fun navigateMatch(forward: Boolean) {
    val idx = if (forward) (s.currentMatchIndex + 1) % n
              else        (s.currentMatchIndex - 1 + n) % n

    // ← YEH NAYI LINE: match ki page pe automatically jump karo
    _state.update { it.copy(currentMatchIndex = idx, currentPage = results[idx].page + 1) }
}
```

---

### Feature 5 — Page Thumbnail Strip
- Bottom mein ek horizontal scrollable strip
- Har page ka number ek small tile mein
- Current page highlighted (blue background)
- Tap karo → direct usi page pe jaao
- TopAppBar ke grid icon se toggle karo

---

## PART 7 — Pixel-Perfect Highlights (Future Upgrade)

Abhi jo bounds hain wo **line-level accurate** hain — matlab correct line pe highlight hoga, lekin exact character width match nahi hoga agar PDF ka font proportional hai.

**100% pixel-perfect ke liye PDFBox TextPosition chaiye:**

```kotlin
class PositionExtractor : PDFTextStripper() {
    val wordPositions = mutableListOf<Pair<String, TextPosition>>()

    override fun writeString(text: String, textPositions: List<TextPosition>) {
        textPositions.forEach { tp ->
            wordPositions.add(text to tp)
        }
    }
}

// Use:
val extractor = PositionExtractor()
extractor.startPage = pageIndex + 1
extractor.endPage   = pageIndex + 1
extractor.getText(doc)

// Har TextPosition mein:
// tp.x, tp.y          = PDF coordinate space (origin = bottom-left)
// tp.width            = character width
// tp.heightDir        = character height
// → PDFView ke scale factor se multiply karo → screen pixels
```

Lekin yeh heavy operation hai. Tab karo jab performance acceptable lage.

---

## Summary

| Problem | Fix |
|---------|-----|
| Duplicate page matches | `pos += lowerQ.length` |
| Same word pe multiple occurrences miss hona | Line-by-line scan, per-occurrence SearchMatch |
| Koi visual highlight nahi tha | Compose Canvas overlay on top of PDFView |
| Active vs other matches same dikhte the | 3-tier colour system (Yellow / Orange / Blue badge) |
| Page jump nahi hota tha search navigate karne pe | `navigateMatch()` mein `currentPage` update kiya |
| SAF permission crash | try-catch + atomic file copy |
| Rendering smooth nahi tha | pageSnap+pageFling+autoSpacing+bestQuality |
