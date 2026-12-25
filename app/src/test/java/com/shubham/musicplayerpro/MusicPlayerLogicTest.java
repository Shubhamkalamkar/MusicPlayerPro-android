package com.shubham.musicplayerpro;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MusicPlayerLogicTest {

    @Test
    public void formatDuration_handlesStandardAndEdgeCases() {
        assertEquals("00:00", TimeUtils.formatDuration(0L));
        assertEquals("00:00", TimeUtils.formatDuration(-500L));
        assertEquals("00:00", TimeUtils.formatDuration((String) null));
        assertEquals("00:00", TimeUtils.formatDuration("not_a_number"));
        assertEquals("03:45", TimeUtils.formatDuration(225_000L));
        assertEquals("1:01:05", TimeUtils.formatDuration(3_665_000L));
    }

    @Test
    public void audioModel_normalizesUnknownFieldsAndFolder() {
        AudioModel song = new AudioModel(10L, "/storage/emulated/0/Music/test.mp3",
                "Test Track", "<unknown>", "", 5L, 180_000L, 100L, 2048L);

        assertEquals("Test Track", song.getTitle());
        assertEquals("Unknown Artist", song.getArtist());
        assertEquals("Unknown Album", song.getAlbum());
        assertEquals("Music", song.getFolderName());
        assertEquals(180_000L, song.getDurationMs());
        assertEquals("180000", song.getDuration());
    }

    @Test
    public void formatFileSize_formatsKilobytesAndMegabytes() {
        assertEquals("Unknown", TimeUtils.formatFileSize(0L));
        assertEquals("512.0 KB", TimeUtils.formatFileSize(512 * 1024L));
        assertEquals("4.50 MB", TimeUtils.formatFileSize((long) (4.5 * 1024 * 1024)));
    }

    @Test
    public void queueOperations_maintainCurrentIndexCorrectly() {
        AudioModel s1 = new AudioModel("/a.mp3", "A", "1000");
        AudioModel s2 = new AudioModel("/b.mp3", "B", "2000");
        AudioModel s3 = new AudioModel("/c.mp3", "C", "3000");

        MyMediaPlayer.setQueue(Arrays.asList(s1, s2), 1);
        assertEquals(2, MyMediaPlayer.getQueue().size());
        assertEquals(1, MyMediaPlayer.currentIndex);

        MyMediaPlayer.playNextInQueue(s3);
        assertEquals(3, MyMediaPlayer.getQueue().size());
        assertEquals(s3, MyMediaPlayer.getQueue().get(2));

        assertFalse(MyMediaPlayer.removeFromQueue(1));
        assertTrue(MyMediaPlayer.removeFromQueue(0));
        assertEquals(0, MyMediaPlayer.currentIndex);
    }

    @Test
    public void lyricsHelper_parsesLrcTimestampsCleanly() {
        String raw = "[ti:Midnight]\n[ar:Nova]\n[00:12.34]First line\n[00:18.00][01:02.50]Chorus line\n";
        assertEquals("First line\nChorus line", LyricsHelper.parseLrcText(raw));
    }
}
