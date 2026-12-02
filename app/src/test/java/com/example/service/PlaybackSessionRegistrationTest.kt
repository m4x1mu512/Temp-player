package com.example.service

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The media session has to be registered with the playback service.
 *
 * Media3 watches only the sessions that were added to the service: that is what creates the
 * media notification and what promotes the service to the foreground. A session that is built
 * and kept in a field is invisible to Media3 - there was never a notification, the service
 * stayed an ordinary background service, and Android stopped it about a minute into the
 * playback. The music stopped with it.
 *
 * The check reads the sources: the registration cannot be observed from a plain unit test, it
 * needs a running service with a connected controller.
 */
class PlaybackSessionRegistrationTest {

    private fun sourceFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath")
        )
        return candidates.firstOrNull { it.isFile } ?: File(relativePath)
    }

    private fun serviceSource(): String =
        sourceFile("src/main/java/com/example/service/PlaybackService.kt").readText()

    private fun manifestSource(): String = sourceFile("src/main/AndroidManifest.xml").readText()

    @Test
    fun `the session is added to the service`() {
        val source = serviceSource()
        assertTrue(
            "PlaybackService has to call addSession(session): Media3 watches only the " +
                "sessions of the service, and without them there is no media notification " +
                "and no foreground service",
            Regex("""addSession\(\s*session\s*\)""").containsMatchIn(source)
        )
    }

    @Test
    fun `the session is added after it was built`() {
        val source = serviceSource()
        val built = source.indexOf("MediaSession.Builder(this")
        val added = source.indexOf("addSession(session)")
        assertTrue("the session has to be built", built >= 0)
        assertTrue("the session has to be added to the service", added >= 0)
        assertTrue("the session has to be added after it was built", added > built)
    }

    @Test
    fun `the notification provider is set before the session is added`() {
        val source = serviceSource()
        val provider = source.indexOf("setMediaNotificationProvider(")
        val added = source.indexOf("addSession(session)")
        assertTrue("the notification provider has to be set", provider >= 0)
        assertTrue(
            "the notification provider has to be set before the session is added",
            provider < added
        )
    }

    @Test
    fun `the service connects a controller to its own session`() {
        val source = serviceSource()
        assertTrue(
            "PlaybackService has to connect a MediaController to its own session: Media3 " +
                "watches a session through a connected controller, and only a watched session " +
                "gets a media notification and a foreground service",
            "MediaController.Builder(this" in source
        )
    }

    @Test
    fun `the media button receiver is declared`() {
        assertTrue(
            "the manifest has to declare androidx.media3.session.MediaButtonReceiver: " +
                "Media3 expects exactly one receiver for MEDIA_BUTTON",
            "androidx.media3.session.MediaButtonReceiver" in manifestSource()
        )
    }

    @Test
    fun `the service is a media playback foreground service`() {
        assertTrue(
            "the service has to be declared with foregroundServiceType mediaPlayback",
            "android:foregroundServiceType=\"mediaPlayback\"" in manifestSource()
        )
    }
}
