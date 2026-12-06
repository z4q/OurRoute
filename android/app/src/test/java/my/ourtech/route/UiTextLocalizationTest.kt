package my.ourtech.route

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UiTextLocalizationTest {
    @Test fun composableTextAndAccessibilityLabelsUseStringResources() {
        val sourceRoot = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("android/app/src/main/java")
        ).firstOrNull { it.isDirectory }
        assertTrue("Could not locate Android Kotlin source tree", sourceRoot != null)

        val hardcodedText = Regex("\\b(?:Text|setText|setContentText|setContentTitle|setTitle)\\s*\\(\\s*(?:text\\s*=\\s*)?\"([^\"\\\\]*(?:\\\\.[^\"\\\\]*)*)\"")
        val hardcodedAccessibilityLabel = Regex("\\bcontentDescription\\s*=\\s*\"([^\"\\\\]*(?:\\\\.[^\"\\\\]*)*)\"")
        val violations = sourceRoot!!.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { source ->
                val text = source.readText()
                (hardcodedText.findAll(text) + hardcodedAccessibilityLabel.findAll(text))
                    .mapNotNull { match ->
                        val value = match.groupValues[1]
                        // The gaming glyph is an icon, not translatable prose.
                        if (value == "🎮") null else "${source.path}: ${match.value}"
                    }
            }
            .toList()

        assertTrue(
            "Move user-facing Compose literals into string resources:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }
}
