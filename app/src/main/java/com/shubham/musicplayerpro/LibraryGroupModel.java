package com.shubham.musicplayerpro;

import java.util.ArrayList;
import java.util.List;

public class LibraryGroupModel {
    public static final int TYPE_FOLDER = 0;
    public static final int TYPE_ALBUM = 1;
    public static final int TYPE_ARTIST = 2;

    private final int type;
    private final String key;
    private final String title;
    private final String subtitle;
    private final AudioModel sampleSong;
    private final ArrayList<AudioModel> songs;

    public LibraryGroupModel(int type, String key, String title, String subtitle,
                             AudioModel sampleSong, List<AudioModel> songs) {
        this.type = type;
        this.key = key;
        this.title = title;
        this.subtitle = subtitle;
        this.sampleSong = sampleSong;
        this.songs = new ArrayList<>();
        if (songs != null) {
            this.songs.addAll(songs);
        }
    }

    public int getType() {
        return type;
    }

    public String getKey() {
        return key;
    }

    public String getTitle() {
        return title;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public AudioModel getSampleSong() {
        return sampleSong;
    }

    public ArrayList<AudioModel> getSongs() {
        return songs;
    }
}
