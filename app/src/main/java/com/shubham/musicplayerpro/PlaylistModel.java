package com.shubham.musicplayerpro;

import java.util.ArrayList;
import java.util.List;

public class PlaylistModel {
    private final String id;
    private String name;
    private final ArrayList<String> songPaths;

    public PlaylistModel(String id, String name, List<String> songPaths) {
        this.id = id;
        this.name = name;
        this.songPaths = new ArrayList<>();
        if (songPaths != null) {
            this.songPaths.addAll(songPaths);
        }
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public ArrayList<String> getSongPaths() {
        return songPaths;
    }
}
