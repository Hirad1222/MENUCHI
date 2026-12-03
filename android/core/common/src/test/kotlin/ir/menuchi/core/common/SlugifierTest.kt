package ir.menuchi.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlugifierTest {

    @Test
    fun `slugifies mixed case text with punctuation`() {
        assertEquals("my-cool-menu", Slugifier.slugify("My Cool Menu!"))
    }

    @Test
    fun `falls back to an epoch based slug for non ascii names`() {
        val slug = Slugifier.slugify("منوی رستوران")
        assertTrue("expected 'menu-' prefix in '$slug'", slug.startsWith("menu-"))
        assertNotNull(slug.removePrefix("menu-").toLongOrNull())
    }

    @Test
    fun `strips accents from latin letters`() {
        assertEquals("cafe-tehran", Slugifier.slugify("Café Téhran"))
    }

    @Test
    fun `collapses consecutive separators into a single dash`() {
        assertEquals("n-y-c", Slugifier.slugify("  n   --  y  __  c  "))
    }
}
