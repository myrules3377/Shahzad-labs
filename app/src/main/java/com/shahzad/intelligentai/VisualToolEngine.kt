package com.shahzad.intelligentai

import java.util.Locale

/**
 * Deterministic, on-device helpers for Shahzad premium visual-planning tools.
 * These helpers create text plans only; they do not render or edit image files.
 */
object VisualToolEngine {
    fun validateImageAttachment(mimeType: String?, byteCount: Int) {
        require(mimeType?.startsWith("image/") == true) { "Image analysis ke liye image file attach karein." }
        require(byteCount in 1..(15 * 1024 * 1024)) { "Image attachment 15 MB ya us se chhoti honi chahiye." }
    }

    fun buildImagePrompt(input: String): String {
        val subject = required(input)
        return """IMAGE GENERATION PROMPT
Subject: $subject
Composition: Define subject placement, camera angle, framing and visual hierarchy.
Lighting: Specify light direction, softness, contrast and atmosphere.
Style: State medium, visual references in descriptive terms, palette and texture.
Background: Describe setting and depth without competing with the subject.
Output: Specify aspect ratio, intended platform and detail level.
Constraints: Avoid ambiguous wording; list unwanted elements separately.
Note: This is a structured prompt draft, not an image-generation result."""
    }

    fun planStyleComposition(input: String): String {
        val brief = required(input)
        return """STYLE & COMPOSITION PLAN
Brief: $brief

1. Framing: choose a wide, medium or close composition to match the subject.
2. Focal point: identify one primary subject and keep visual hierarchy clear.
3. Camera/view: state eye-level, top-down, isometric or another intentional view.
4. Lighting: define direction, softness, contrast and color temperature.
5. Palette: choose a limited palette with readable foreground/background contrast.
6. Depth: separate foreground, subject and background where appropriate.
7. Consistency: keep style, perspective, shadows and scale coherent.
8. Accessibility: preserve legibility and avoid relying on color alone.

Review these choices against the target platform before production."""
    }

    fun planColorTokens(input: String): String {
        val brief = input.trim().ifBlank { "Premium neutral interface with a clear accent" }
        return """COLOR PALETTE & THEME TOKENS
Brief: $brief

LIGHT
background = #F7F8FC
surface = #FFFFFF
surfaceVariant = #ECEFF5
textPrimary = #171923
textSecondary = #5B6270
primary = #5145CD
onPrimary = #FFFFFF
border = #D9DDE7
success = #16794B
warning = #946200
error = #B42318

DARK
background = #0B0D14
surface = #151925
surfaceVariant = #202638
textPrimary = #F4F5FA
textSecondary = #B2B8C7
primary = #A69BFF
onPrimary = #17132F
border = #343B4D
success = #5DD39E
warning = #F2C66D
error = #FF8585

TOKENS
radius.small = 8dp
radius.medium = 14dp
radius.large = 22dp
spacing.unit = 4dp
focus.ring = primary
Use semantic tokens rather than hard-coding colors in individual components. Check contrast with the final chosen colors; these are starter suggestions, not an accessibility certification."""
    }

    fun designIconBadge(input: String): String {
        val brief = required(input)
        val words = brief.split(Regex("\\s+")).filter { it.isNotBlank() }
        val label = words.take(3).joinToString(" ").replaceFirstChar { it.uppercase(Locale.ROOT) }
        return """ICON & BADGE CONCEPT
Brief: $brief
Suggested label: ${label.ifBlank { "Status" }}
Icon direction: one simple, recognizable metaphor; avoid unnecessary detail.
Shape: consistent stroke weight, balanced padding and a clear silhouette.
Badge: short label (ideally 1–2 words), semantic color and readable contrast.
States: define default, selected, disabled and error variants if interactive.
Accessibility: provide a text label/content description; do not communicate status by color alone.
Deliverable: concept specification only; no vector asset has been drawn."""
    }

    fun buildDiagramText(input: String): String {
        val brief = required(input)
        val steps = brief.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(12)
        val nodes = if (steps.size >= 2) steps else listOf("Start", brief, "Review result", "End")
        val safe = nodes.mapIndexed { index, value ->
            val cleaned = value.replace(Regex("[^\\p{L}\\p{N} _-]"), " ").trim().take(60).ifBlank { "Step ${index + 1}" }
            "N${index + 1}[${cleaned}]"
        }
        return buildString {
            appendLine("FLOWCHART TEXT (Mermaid)")
            appendLine("flowchart TD")
            safe.forEach { appendLine("    $it") }
            for (i in 1 until safe.size) appendLine("    N$i --> N${i + 1}")
            appendLine()
            appendLine("Review node names and sequence before using this diagram.")
        }
    }

    fun makeAssetChecklist(input: String): String {
        val brief = required(input)
        val common = listOf("Primary hero/subject visual", "Supporting/background visual", "App or project logo", "Icon set and status badges", "Light-theme variants", "Dark-theme variants", "Thumbnail/crop variants", "Accessible alt text and content descriptions", "Source/licence and attribution notes", "Export sizes and formats")
        return buildString {
            appendLine("VISUAL ASSET CHECKLIST")
            appendLine("Project: $brief")
            common.forEach { appendLine("[ ] $it") }
            appendLine()
            appendLine("Track each asset's owner, source, dimensions, format, approval and final file path.")
        }
    }

    fun makePosterCopy(input: String): String {
        val brief = required(input)
        val headline = brief.lines().first().take(70)
        return """POSTER / THUMBNAIL COPY DRAFT
Topic: $brief
Headline: ${headline.ifBlank { "Make the idea clear" }}
Supporting line: One short sentence explaining the main benefit.
Call to action: Explore more
Layout note: Keep the headline dominant and readable at small thumbnail size.
Check spelling, factual claims, platform dimensions and text-safe margins before publishing."""
    }

    private fun required(input: String): String {
        require(input.isNotBlank()) { "Required input missing. Brief enter karein." }
        return input.trim()
    }
}
