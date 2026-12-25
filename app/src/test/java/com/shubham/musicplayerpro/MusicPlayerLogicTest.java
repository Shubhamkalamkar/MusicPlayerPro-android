package com.shubham.musicplayerpro;

import org.junit.Test;

import java.util.ArrayList;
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

        assertTrue(MyMediaPlayer.moveQueueItem(2, 0));
        assertEquals(s3, MyMediaPlayer.getQueue().get(0));
        assertEquals(2, MyMediaPlayer.currentIndex);

        assertFalse(MyMediaPlayer.removeFromQueue(2));
        assertTrue(MyMediaPlayer.removeFromQueue(0));
        assertEquals(1, MyMediaPlayer.currentIndex);
    }

    @Test
    public void lyricsHelper_parsesSyncedLrcAndFindsActiveLine() {
        String raw = "[ti:Midnight]\n[ar:Nova]\n[00:12.34]First line\n[00:18.00][01:02.50]Chorus line\n";
        assertEquals("First line\nChorus line", LyricsHelper.parseLrcText(raw));

        ArrayList<LyricsHelper.LyricsLine> synced = LyricsHelper.parseSyncedLrc(raw);
        assertEquals(3, synced.size());
        assertEquals(12_340L, synced.get(0).timestampMs);
        assertEquals("First line", synced.get(0).text);
        assertEquals(62_500L, synced.get(2).timestampMs);

        assertEquals(0, LyricsHelper.findActiveLineIndex(synced, 13_000L));
        assertEquals(1, LyricsHelper.findActiveLineIndex(synced, 18_500L));
        assertEquals(2, LyricsHelper.findActiveLineIndex(synced, 70_000L));
    }

    @Test
    public void abLoop_validatesPointsAndClearsCleanly() {
        MyMediaPlayer.clearAbLoop();
        assertFalse(MyMediaPlayer.isAbLoopActive());

        MyMediaPlayer.setAbLoopStartMs(10_000);
        MyMediaPlayer.setAbLoopEndMs(10_200); // too close
        assertFalse(MyMediaPlayer.isAbLoopActive());

        MyMediaPlayer.setAbLoopEndMs(25_000);
        assertTrue(MyMediaPlayer.isAbLoopActive());
        assertEquals(10_000, MyMediaPlayer.getAbLoopStartMs());
        assertEquals(25_000, MyMediaPlayer.getAbLoopEndMs());

        MyMediaPlayer.clearAbLoop();
        assertFalse(MyMediaPlayer.isAbLoopActive());
    }

    @Test
    public void podcastDurationParser_handlesSecondsMmSsAndHhMmSs() {
        assertEquals(0L, PodcastRepository.parseDurationToMs(null));
        assertEquals(0L, PodcastRepository.parseDurationToMs(""));
        assertEquals(90_000L, PodcastRepository.parseDurationToMs("90"));
        assertEquals(185_000L, PodcastRepository.parseDurationToMs("03:05"));
        assertEquals(3_723_000L, PodcastRepository.parseDurationToMs("1:02:03"));
    }

    @Test
    public void streamAudioModel_identifiesRemoteAndLiveStreams() {
        AudioModel radio = AudioModel.createStream(
                "https://stream.example.com/mirchi.mp3",
                "Radio Mirchi", "India • MP3 128kbps", "Live Radio", "", 0L, true);
        assertEquals("Radio Mirchi", radio.getTitle());
        assertEquals("Online Stream", radio.getFolderName());
        assertTrue(radio.isLiveStream());
        assertTrue(radio.isRemoteUrl());

        AudioModel episode = AudioModel.createStream(
                "https://cdn.example.com/ep1.mp3",
                "Episode 1", "Tech Show", "Host", "https://cdn.example.com/art.jpg", 1800_000L, false);
        assertFalse(episode.isLiveStream());
        assertTrue(episode.isRemoteUrl());
        assertEquals(1800_000L, episode.getDurationMs());
    }
}
