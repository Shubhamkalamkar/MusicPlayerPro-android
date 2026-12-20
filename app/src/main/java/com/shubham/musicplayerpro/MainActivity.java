package com.shubham.musicplayerpro;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements
        MusicListAdapter.SongActionListener,
        PlaylistAdapter.PlaylistListener,
        MyMediaPlayer.PlaybackListener {

    private static final int REQ_AUDIO_PERMISSION = 123;
    private static final int REQ_NOTIFICATION_PERMISSION = 124;

    private static final int TAB_SONGS = 0;
    private static final int TAB_FAVORITES = 1;
    private static final int TAB_PLAYLISTS = 2;
    private static final int TAB_RECENT = 3;

    private RecyclerView recyclerView;
    private LinearLayout emptyStateContainer;
    private TextView noMusicTextView;
    private MaterialButton grantPermissionBtn;
    private TextView songsCountText;
    private EditText searchInput;
    private ImageButton clearSearchBtn;
    private ImageButton shuffleAllBtn;
    private ImageButton refreshBtn;
    private ImageButton sortBtn;
    private ImageButton newPlaylistBtn;
    private ProgressBar loadingSpinner;
    private TabLayout tabLayout;

    private LinearLayout playlistSubheader;
    private TextView activePlaylistTitle;
    private ImageButton backPlaylistsBtn;
    private TextView playAllPlaylistBtn;

    // Mini-player views
    private LinearLayout miniPlayerContainer;
    private ProgressBar miniProgressBar;
    private ImageView miniAlbumArt;
    private TextView miniSongTitle;
    private TextView miniSongArtist;
    private ImageButton miniPrevBtn;
    private ImageButton miniPlayPauseBtn;
    private ImageButton miniNextBtn;

    private MusicPreferences prefs;
    private MusicListAdapter songAdapter;
    private PlaylistAdapter playlistAdapter;

    private final ArrayList<AudioModel> allSongs = new ArrayList<>();
    private final ArrayList<AudioModel> displayedSongs = new ArrayList<>();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private int currentTab = TAB_SONGS;
    private String searchQuery = "";
    private PlaylistModel activePlaylist = null;
    private boolean hasLoadedOnce = false;
    private int miniArtSizePx;

    private final Runnable miniProgressRunnable = new Runnable() {
        @Override
        public void run() {
            updateMiniPlayerProgress();
            if (MyMediaPlayer.isPlaying()) {
                uiHandler.postDelayed(this, 500L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }
        EdgeToEdgeHelper.apply(this, findViewById(R.id.main_root));

        prefs = new MusicPreferences(this);
        miniArtSizePx = (int) (44 * getResources().getDisplayMetrics().density);

        bindViews();
        setupTabs();
        setupListeners();
        setupBackNavigation();

        songAdapter = new MusicListAdapter(new ArrayList<>(), this, this);
        playlistAdapter = new PlaylistAdapter(new ArrayList<>(), this);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(songAdapter);

        if (checkAudioPermission()) {
            loadMusicAsync(false);
            requestNotificationPermissionIfNeeded();
        } else {
            showPermissionState(false);
            requestAudioPermission();
        }
    }

    private void bindViews() {
        recyclerView = findViewById(R.id.recycler_view);
        emptyStateContainer = findViewById(R.id.empty_state_container);
        noMusicTextView = findViewById(R.id.no_songs_text);
        grantPermissionBtn = findViewById(R.id.btn_grant_permission);
        songsCountText = findViewById(R.id.songs_count_text);
        searchInput = findViewById(R.id.search_input);
        clearSearchBtn = findViewById(R.id.btn_clear_search);
        shuffleAllBtn = findViewById(R.id.btn_shuffle_all);
        refreshBtn = findViewById(R.id.btn_refresh);
        sortBtn = findViewById(R.id.btn_sort);
        newPlaylistBtn = findViewById(R.id.btn_new_playlist);
        loadingSpinner = findViewById(R.id.loading_spinner);
        tabLayout = findViewById(R.id.tab_layout);

        playlistSubheader = findViewById(R.id.playlist_subheader);
        activePlaylistTitle = findViewById(R.id.active_playlist_title);
        backPlaylistsBtn = findViewById(R.id.btn_back_playlists);
        playAllPlaylistBtn = findViewById(R.id.btn_play_all_playlist);

        miniPlayerContainer = findViewById(R.id.mini_player_container);
        miniProgressBar = findViewById(R.id.mini_progress_bar);
        miniAlbumArt = findViewById(R.id.mini_album_art);
        miniSongTitle = findViewById(R.id.mini_song_title);
        miniSongArtist = findViewById(R.id.mini_song_artist);
        miniPrevBtn = findViewById(R.id.mini_btn_prev);
        miniPlayPauseBtn = findViewById(R.id.mini_btn_play_pause);
        miniNextBtn = findViewById(R.id.mini_btn_next);
        miniSongTitle.setSelected(true);
    }

    private void setupTabs() {
        tabLayout.addTab(tabLayout.newTab().setText("Songs"));
        tabLayout.addTab(tabLayout.newTab().setText("Favorites"));
        tabLayout.addTab(tabLayout.newTab().setText("Playlists"));
        tabLayout.addTab(tabLayout.newTab().setText("Recent"));

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                if (currentTab != TAB_PLAYLISTS) {
                    activePlaylist = null;
                }
                refreshDisplayedList();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (tab.getPosition() == TAB_PLAYLISTS && activePlaylist != null) {
                    activePlaylist = null;
                    refreshDisplayedList();
                }
            }
        });
    }

    private void setupListeners() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                clearSearchBtn.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                refreshDisplayedList();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        clearSearchBtn.setOnClickListener(v -> searchInput.setText(""));
        shuffleAllBtn.setOnClickListener(v -> shuffleAndPlayAll());
        refreshBtn.setOnClickListener(v -> {
            if (checkAudioPermission()) {
                loadMusicAsync(true);
            } else {
                requestAudioPermission();
            }
        });
        sortBtn.setOnClickListener(v -> showSortDialog());
        newPlaylistBtn.setOnClickListener(v -> showCreatePlaylistDialog(null));
        activePlaylistTitle.setOnClickListener(v -> {
            if (activePlaylist != null) {
                showRenamePlaylistDialog(activePlaylist);
            }
        });

        backPlaylistsBtn.setOnClickListener(v -> {
            activePlaylist = null;
            refreshDisplayedList();
        });

        playAllPlaylistBtn.setOnClickListener(v -> {
            if (!displayedSongs.isEmpty()) {
                MyMediaPlayer.setQueue(displayedSongs, 0);
                MusicPlaybackService.playIndex(this, 0);
                openPlayerActivity();
            }
        });

        grantPermissionBtn.setOnClickListener(v -> {
            String perm = getRequiredAudioPermission();
            if (ActivityCompat.shouldShowRequestPermissionRationale(this, perm)) {
                ActivityCompat.requestPermissions(this, new String[]{perm}, REQ_AUDIO_PERMISSION);
            } else {
                openAppSettings();
            }
        });

        miniPlayerContainer.setOnClickListener(v -> openPlayerActivity());
        miniPlayPauseBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE));
        miniNextBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_NEXT));
        miniPrevBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_PREVIOUS));
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!searchQuery.isEmpty()) {
                    searchInput.setText("");
                    return;
                }
                if (currentTab == TAB_PLAYLISTS && activePlaylist != null) {
                    activePlaylist = null;
                    refreshDisplayedList();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
    }

    private void shuffleAndPlayAll() {
        List<AudioModel> pool = !displayedSongs.isEmpty() ? displayedSongs : allSongs;
        if (pool.isEmpty()) {
            Toast.makeText(this, R.string.no_songs_found, Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.setShuffleEnabled(true);
        int startIdx = new java.util.Random().nextInt(pool.size());
        MyMediaPlayer.setQueue(pool, startIdx);
        MusicPlaybackService.playIndex(this, startIdx);
        openPlayerActivity();
    }

    private void showRenamePlaylistDialog(PlaylistModel playlist) {
        EditText input = new EditText(this);
        input.setText(playlist.getName());
        input.setSelection(playlist.getName().length());
        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Rename Playlist")
                .setView(container)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (prefs.renamePlaylist(playlist.getId(), name)) {
                        activePlaylist.setName(name);
                        refreshDisplayedList();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadMusicAsync(boolean showRefreshToast) {
        if (!hasLoadedOnce) {
            loadingSpinner.setVisibility(View.VISIBLE);
            emptyStateContainer.setVisibility(View.GONE);
        }
        ioExecutor.execute(() -> {
            ArrayList<AudioModel> loaded = new ArrayList<>();
            String[] projection = {
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.ALBUM_ID,
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.SIZE
            };
            String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";

            try (Cursor cursor = getContentResolver().query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    null,
                    null
            )) {
                if (cursor != null) {
                    int idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
                    int titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
                    int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                    int albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
                    int albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
                    int dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
                    int durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION);
                    int dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
                    int sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE);

                    while (cursor.moveToNext()) {
                        String path = dataCol >= 0 ? cursor.getString(dataCol) : null;
                        if (path == null || path.isEmpty() || !new File(path).exists()) {
                            continue;
                        }
                        long id = idCol >= 0 ? cursor.getLong(idCol) : 0L;
                        String title = titleCol >= 0 ? cursor.getString(titleCol) : "";
                        String artist = artistCol >= 0 ? cursor.getString(artistCol) : "";
                        String album = albumCol >= 0 ? cursor.getString(albumCol) : "";
                        long albumId = albumIdCol >= 0 ? cursor.getLong(albumIdCol) : 0L;
                        long durationMs = durationCol >= 0 ? cursor.getLong(durationCol) : 0L;
                        long dateAdded = dateCol >= 0 ? cursor.getLong(dateCol) : 0L;
                        long sizeBytes = sizeCol >= 0 ? cursor.getLong(sizeCol) : 0L;

                        loaded.add(new AudioModel(id, path, title, artist, album, albumId, durationMs, dateAdded, sizeBytes));
                    }
                }
            } catch (Exception ignored) {
            }

            uiHandler.post(() -> {
                loadingSpinner.setVisibility(View.GONE);
                hasLoadedOnce = true;
                allSongs.clear();
                allSongs.addAll(loaded);
                MyMediaPlayer.setLibrarySongs(allSongs);
                MyMediaPlayer.restoreSavedSessionIfIdle(MainActivity.this, allSongs);
                refreshDisplayedList();
                updateMiniPlayerUI();
                if (showRefreshToast) {
                    Toast.makeText(MainActivity.this,
                            "Library refreshed (" + allSongs.size() + " tracks)",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void refreshDisplayedList() {
        if (!checkAudioPermission()) {
            showPermissionState(false);
            return;
        }
        grantPermissionBtn.setVisibility(View.GONE);

        if (currentTab == TAB_PLAYLISTS && activePlaylist == null) {
            playlistSubheader.setVisibility(View.GONE);
            ArrayList<PlaylistModel> playlists = prefs.getPlaylists();
            ArrayList<PlaylistModel> filteredPlaylists = new ArrayList<>();
            String q = searchQuery.toLowerCase(Locale.getDefault());
            for (PlaylistModel p : playlists) {
                if (q.isEmpty() || p.getName().toLowerCase(Locale.getDefault()).contains(q)) {
                    filteredPlaylists.add(p);
                }
            }
            if (recyclerView.getAdapter() != playlistAdapter) {
                recyclerView.setAdapter(playlistAdapter);
            }
            playlistAdapter.updatePlaylists(filteredPlaylists);
            songsCountText.setText(filteredPlaylists.size() == 1 ? "1 playlist" : filteredPlaylists.size() + " playlists");
            if (filteredPlaylists.isEmpty()) {
                recyclerView.setVisibility(View.GONE);
                emptyStateContainer.setVisibility(View.VISIBLE);
                noMusicTextView.setText(R.string.no_playlists_found);
            } else {
                recyclerView.setVisibility(View.VISIBLE);
                emptyStateContainer.setVisibility(View.GONE);
            }
            return;
        }

        if (recyclerView.getAdapter() != songAdapter) {
            recyclerView.setAdapter(songAdapter);
        }

        ArrayList<AudioModel> base = new ArrayList<>();
        if (currentTab == TAB_SONGS) {
            playlistSubheader.setVisibility(View.GONE);
            base.addAll(allSongs);
            sortSongsList(base);
        } else if (currentTab == TAB_FAVORITES) {
            playlistSubheader.setVisibility(View.GONE);
            Set<String> favs = prefs.getFavoritePaths();
            for (AudioModel s : allSongs) {
                if (favs.contains(s.getPath())) {
                    base.add(s);
                }
            }
            sortSongsList(base);
        } else if (currentTab == TAB_PLAYLISTS && activePlaylist != null) {
            // Reload latest copy of activePlaylist from prefs
            PlaylistModel fresh = findPlaylistById(activePlaylist.getId());
            if (fresh != null) {
                activePlaylist = fresh;
            }
            playlistSubheader.setVisibility(View.VISIBLE);
            activePlaylistTitle.setText(activePlaylist.getName());
            Map<String, AudioModel> byPath = buildSongMap();
            for (String path : activePlaylist.getSongPaths()) {
                AudioModel match = byPath.get(path);
                if (match != null) {
                    base.add(match);
                }
            }
        } else if (currentTab == TAB_RECENT) {
            playlistSubheader.setVisibility(View.GONE);
            Map<String, AudioModel> byPath = buildSongMap();
            for (String path : prefs.getRecentlyPlayedPaths()) {
                AudioModel match = byPath.get(path);
                if (match != null) {
                    base.add(match);
                }
            }
        }

        displayedSongs.clear();
        String q = searchQuery.toLowerCase(Locale.getDefault());
        for (AudioModel s : base) {
            if (q.isEmpty()
                    || s.getTitle().toLowerCase(Locale.getDefault()).contains(q)
                    || s.getArtist().toLowerCase(Locale.getDefault()).contains(q)
                    || s.getAlbum().toLowerCase(Locale.getDefault()).contains(q)) {
                displayedSongs.add(s);
            }
        }

        songAdapter.updateSongs(displayedSongs);
        songsCountText.setText(displayedSongs.size() == 1 ? "1 track" : displayedSongs.size() + " tracks");

        if (displayedSongs.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.VISIBLE);
            if (currentTab == TAB_FAVORITES) {
                noMusicTextView.setText(R.string.no_favorites_found);
            } else if (currentTab == TAB_RECENT) {
                noMusicTextView.setText("No recently played tracks yet.");
            } else if (currentTab == TAB_PLAYLISTS && activePlaylist != null) {
                noMusicTextView.setText("This playlist is empty. Add songs from the 3-dot menu!");
            } else {
                noMusicTextView.setText(R.string.no_songs_found);
            }
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            emptyStateContainer.setVisibility(View.GONE);
        }
    }

    private Map<String, AudioModel> buildSongMap() {
        Map<String, AudioModel> map = new HashMap<>();
        for (AudioModel s : allSongs) {
            map.put(s.getPath(), s);
        }
        return map;
    }

    private PlaylistModel findPlaylistById(String id) {
        for (PlaylistModel p : prefs.getPlaylists()) {
            if (p.getId().equals(id)) return p;
        }
        return null;
    }

    private void sortSongsList(List<AudioModel> list) {
        int order = prefs.getSortOrder();
        Collections.sort(list, (a, b) -> {
            switch (order) {
                case MusicPreferences.SORT_ARTIST:
                    return a.getArtist().compareToIgnoreCase(b.getArtist());
                case MusicPreferences.SORT_DATE_ADDED:
                    return Long.compare(b.getDateAdded(), a.getDateAdded());
                case MusicPreferences.SORT_DURATION:
                    return Long.compare(b.getDurationMs(), a.getDurationMs());
                case MusicPreferences.SORT_TITLE:
                default:
                    return a.getTitle().compareToIgnoreCase(b.getTitle());
            }
        });
    }

    private void showSortDialog() {
        String[] options = {"Title (A–Z)", "Artist (A–Z)", "Recently Added", "Duration (Longest)"};
        int current = prefs.getSortOrder();
        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Sort Songs By")
                .setSingleChoiceItems(options, current, (dialog, which) -> {
                    prefs.setSortOrder(which);
                    refreshDisplayedList();
                    dialog.dismiss();
                })
                .show();
    }

    private void showCreatePlaylistDialog(AudioModel songToAdd) {
        EditText input = new EditText(this);
        input.setHint("Playlist name");
        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle(R.string.create_playlist)
                .setView(container)
                .setPositiveButton("Create", (dialog, which) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Enter a playlist name", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    PlaylistModel created = prefs.createPlaylist(name);
                    if (songToAdd != null) {
                        prefs.addSongToPlaylist(created.getId(), songToAdd.getPath());
                        Toast.makeText(this, "Added to " + created.getName(), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Playlist created", Toast.LENGTH_SHORT).show();
                    }
                    refreshDisplayedList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAddToPlaylistDialog(AudioModel song) {
        ArrayList<PlaylistModel> playlists = prefs.getPlaylists();
        if (playlists.isEmpty()) {
            showCreatePlaylistDialog(song);
            return;
        }
        String[] names = new String[playlists.size() + 1];
        for (int i = 0; i < playlists.size(); i++) {
            names[i] = playlists.get(i).getName();
        }
        names[playlists.size()] = "+ Create New Playlist";

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Add to Playlist")
                .setItems(names, (dialog, which) -> {
                    if (which == playlists.size()) {
                        showCreatePlaylistDialog(song);
                    } else {
                        PlaylistModel target = playlists.get(which);
                        boolean added = prefs.addSongToPlaylist(target.getId(), song.getPath());
                        Toast.makeText(this,
                                added ? "Added to " + target.getName() : "Already in " + target.getName(),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showSongDetailsDialog(AudioModel song) {
        String info = "Title: " + song.getTitle()
                + "\nArtist: " + song.getArtist()
                + "\nAlbum: " + song.getAlbum()
                + "\nDuration: " + TimeUtils.formatDuration(song.getDurationMs())
                + "\nSize: " + TimeUtils.formatFileSize(song.getSizeBytes())
                + "\nPath: " + song.getPath();

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Track Details")
                .setMessage(info)
                .setPositiveButton("OK", null)
                .show();
    }

    private void shareSong(AudioModel song) {
        Uri uri = song.getContentUri();
        if (uri == null) {
            Toast.makeText(this, "Cannot share this track", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("audio/*");
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share " + song.getTitle()));
    }

    // SongActionListener callbacks
    @Override
    public void onSongClicked(AudioModel song, int position) {
        AudioModel active = MyMediaPlayer.getCurrentSong();
        if (active != null && active.getPath().equals(song.getPath()) && MyMediaPlayer.isPrepared()) {
            openPlayerActivity();
            return;
        }
        MyMediaPlayer.setQueue(displayedSongs, position);
        MusicPlaybackService.playIndex(this, position);
        openPlayerActivity();
    }

    @Override
    public void onFavoriteToggled(AudioModel song, int position) {
        boolean isFav = prefs.toggleFavorite(song.getPath());
        Toast.makeText(this, isFav ? "Added to Favorites" : "Removed from Favorites", Toast.LENGTH_SHORT).show();
        if (currentTab == TAB_FAVORITES) {
            refreshDisplayedList();
        } else {
            songAdapter.notifyItemChanged(position);
        }
    }

    @Override
    public void onMoreClicked(AudioModel song, int position, View anchor) {
        ArrayList<String> options = new ArrayList<>();
        options.add("Play Next");
        options.add("Add to Queue");
        options.add("Add to Playlist");
        if (currentTab == TAB_PLAYLISTS && activePlaylist != null) {
            options.add("Remove from Playlist");
        }
        options.add("Share Track");
        options.add("Track Details");

        String[] items = options.toArray(new String[0]);
        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle(song.getTitle())
                .setItems(items, (dialog, which) -> {
                    String chosen = items[which];
                    switch (chosen) {
                        case "Play Next":
                            MyMediaPlayer.playNextInQueue(song);
                            if (MyMediaPlayer.getQueue().size() == 1) {
                                MusicPlaybackService.playIndex(this, 0);
                            }
                            Toast.makeText(this, "Will play next", Toast.LENGTH_SHORT).show();
                            break;
                        case "Add to Queue":
                            MyMediaPlayer.addToQueue(song);
                            if (MyMediaPlayer.getQueue().size() == 1) {
                                MusicPlaybackService.playIndex(this, 0);
                            }
                            Toast.makeText(this, "Added to queue", Toast.LENGTH_SHORT).show();
                            break;
                        case "Add to Playlist":
                            showAddToPlaylistDialog(song);
                            break;
                        case "Remove from Playlist":
                            if (activePlaylist != null) {
                                prefs.removeSongFromPlaylist(activePlaylist.getId(), song.getPath());
                                refreshDisplayedList();
                            }
                            break;
                        case "Share Track":
                            shareSong(song);
                            break;
                        case "Track Details":
                            showSongDetailsDialog(song);
                            break;
                    }
                })
                .show();
    }

    // PlaylistListener callbacks
    @Override
    public void onPlaylistClicked(PlaylistModel playlist) {
        activePlaylist = playlist;
        refreshDisplayedList();
    }

    @Override
    public void onPlaylistDeleteClicked(PlaylistModel playlist) {
        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Delete Playlist")
                .setMessage("Delete \"" + playlist.getName() + "\"?")
                .setPositiveButton("Delete", (d, w) -> {
                    prefs.deletePlaylist(playlist.getId());
                    refreshDisplayedList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openPlayerActivity() {
        Intent intent = new Intent(this, MusicPlayerActivity.class);
        startActivity(intent);
    }

    // Mini-player updates
    private void updateMiniPlayerUI() {
        AudioModel current = MyMediaPlayer.getCurrentSong();
        if (current == null) {
            miniPlayerContainer.setVisibility(View.GONE);
            return;
        }
        miniPlayerContainer.setVisibility(View.VISIBLE);
        miniSongTitle.setText(current.getTitle());
        miniSongArtist.setText(current.getArtist());
        miniPlayPauseBtn.setImageResource(
                MyMediaPlayer.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play_arrow
        );
        AlbumArtLoader.loadAlbumArt(this, current, miniAlbumArt, miniArtSizePx, R.drawable.ic_music_note);
        updateMiniPlayerProgress();
    }

    private void updateMiniPlayerProgress() {
        int dur = MyMediaPlayer.getDurationSafe();
        int pos = MyMediaPlayer.getCurrentPositionSafe();
        if (dur > 0) {
            miniProgressBar.setProgress((int) ((pos * 1000L) / dur));
        } else {
            miniProgressBar.setProgress(0);
        }
    }

    // PlaybackListener callbacks
    @Override
    public void onTrackChanged(AudioModel song, int index) {
        updateMiniPlayerUI();
        songAdapter.notifyDataSetChanged();
    }

    @Override
    public void onPlaybackStateChanged(boolean isPlaying) {
        updateMiniPlayerUI();
        uiHandler.removeCallbacks(miniProgressRunnable);
        if (isPlaying) {
            uiHandler.post(miniProgressRunnable);
        }
    }

    @Override
    public void onQueueChanged() {
        updateMiniPlayerUI();
    }

    @Override
    public void onSleepTimerUpdated(long remainingMillis, boolean stopAfterCurrentTrack) {}

    @Override
    public void onPlaybackError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    // Permissions
    private String getRequiredAudioPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return Manifest.permission.READ_MEDIA_AUDIO;
        }
        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean checkAudioPermission() {
        return ContextCompat.checkSelfPermission(this, getRequiredAudioPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        String perm = getRequiredAudioPermission();
        if (ActivityCompat.shouldShowRequestPermissionRationale(this, perm)) {
            showPermissionState(true);
        } else {
            ActivityCompat.requestPermissions(this, new String[]{perm}, REQ_AUDIO_PERMISSION);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQ_NOTIFICATION_PERMISSION
                );
            }
        }
    }

    private void showPermissionState(boolean showRationale) {
        recyclerView.setVisibility(View.GONE);
        emptyStateContainer.setVisibility(View.VISIBLE);
        noMusicTextView.setText(showRationale
                ? getString(R.string.permission_rationale)
                : getString(R.string.permission_rationale));
        grantPermissionBtn.setVisibility(View.VISIBLE);
        grantPermissionBtn.setText(
                ActivityCompat.shouldShowRequestPermissionRationale(this, getRequiredAudioPermission())
                        ? R.string.grant_permission
                        : R.string.open_settings
        );
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                loadMusicAsync(false);
                requestNotificationPermissionIfNeeded();
            } else {
                showPermissionState(true);
                Toast.makeText(this, "Audio permission denied", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        MyMediaPlayer.addListener(this);
        if (checkAudioPermission()) {
            if (!hasLoadedOnce) {
                loadMusicAsync(false);
            } else {
                refreshDisplayedList();
            }
        } else {
            showPermissionState(false);
        }
        updateMiniPlayerUI();
        uiHandler.removeCallbacks(miniProgressRunnable);
        if (MyMediaPlayer.isPlaying()) {
            uiHandler.post(miniProgressRunnable);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        MyMediaPlayer.removeListener(this);
        uiHandler.removeCallbacks(miniProgressRunnable);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
        ioExecutor.shutdownNow();
    }
}
