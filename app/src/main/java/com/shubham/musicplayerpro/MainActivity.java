package com.shubham.musicplayerpro;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.tabs.TabLayout;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.google.android.gms.tasks.Task;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements
        MusicListAdapter.SongActionListener,
        PlaylistAdapter.PlaylistListener,
        LibraryGroupAdapter.GroupClickListener,
        PodcastShowAdapter.PodcastListener,
        MyMediaPlayer.PlaybackListener {

    private static final int REQ_AUDIO_PERMISSION = 123;
    private static final int REQ_NOTIFICATION_PERMISSION = 124;

    private static final int TAB_SONGS = 0;
    private static final int TAB_FAVORITES = 1;
    private static final int TAB_PLAYLISTS = 2;
    private static final int TAB_RADIO = 3;
    private static final int TAB_PODCASTS = 4;
    private static final int TAB_FOLDERS = 5;
    private static final int TAB_ALBUMS = 6;
    private static final int TAB_ARTISTS = 7;
    private static final int TAB_RECENT = 8;
    private static final int TAB_STATS = 9;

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
    private ImageButton settingsBtn;
    private ProgressBar loadingSpinner;
    private TabLayout tabLayout;

    private LinearLayout playlistSubheader;
    private TextView activePlaylistTitle;
    private ImageButton backPlaylistsBtn;
    private TextView playAllPlaylistBtn;

    private LinearLayout statsSummaryCard;
    private TextView statsListeningTime;
    private TextView statsTotalPlays;
    private TextView statsTopArtist;
    private HorizontalScrollView streamChipsScroll;
    private LinearLayout streamChipsRow;
    private View cardHighlightRadio;
    private View cardHighlightPodcasts;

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
    private LibraryGroupAdapter groupAdapter;
    private PodcastShowAdapter podcastShowAdapter;

    private final ArrayList<AudioModel> rawAllSongs = new ArrayList<>();
    private final ArrayList<AudioModel> allSongs = new ArrayList<>();
    private final ArrayList<AudioModel> displayedSongs = new ArrayList<>();
    private final ArrayList<AudioModel> radioStations = new ArrayList<>();
    private final ArrayList<PodcastShowModel> podcastShows = new ArrayList<>();
    private final ArrayList<AudioModel> podcastEpisodes = new ArrayList<>();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private int currentTab = TAB_SONGS;
    private String searchQuery = "";
    private PlaylistModel activePlaylist = null;
    private LibraryGroupModel activeGroup = null;
    private PodcastShowModel activePodcast = null;
    private String activeRadioCategory = "India";
    private String activePodcastCategory = "Hindi";
    private boolean isLoadingStreams = false;
    private final Runnable streamSearchDebounce = this::triggerStreamLoadForCurrentTab;
    private boolean hasLoadedOnce = false;
    private int miniArtSizePx;
    private boolean reviewAttemptedThisSession = false;
    private AudioModel pendingDeleteSong = null;

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && pendingDeleteSong != null) {
                    handleSongDeletedFromStore(pendingDeleteSong);
                }
                pendingDeleteSong = null;
            });

    private final ActivityResultLauncher<String> exportBackupLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument(), uri -> {
                if (uri != null) {
                    ioExecutor.execute(() -> {
                        boolean ok = BackupRestoreHelper.exportToUri(getApplicationContext(), uri);
                        uiHandler.post(() -> Toast.makeText(MainActivity.this,
                                ok ? "Backup exported successfully" : "Failed to export backup",
                                Toast.LENGTH_SHORT).show());
                    });
                }
            });

    private final ActivityResultLauncher<String[]> importBackupLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    ioExecutor.execute(() -> {
                        String summary = BackupRestoreHelper.importFromUri(getApplicationContext(), uri);
                        uiHandler.post(() -> {
                            if (summary != null) {
                                loadMusicAsync(false);
                                Toast.makeText(MainActivity.this, summary, Toast.LENGTH_LONG).show();
                            } else {
                                Toast.makeText(MainActivity.this, "Invalid backup file", Toast.LENGTH_SHORT).show();
                            }
                        });
                    });
                }
            });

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
        groupAdapter = new LibraryGroupAdapter(this, new ArrayList<>(), this);
        podcastShowAdapter = new PodcastShowAdapter(this, new ArrayList<>(), this);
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
        settingsBtn = findViewById(R.id.btn_settings);
        loadingSpinner = findViewById(R.id.loading_spinner);
        tabLayout = findViewById(R.id.tab_layout);

        playlistSubheader = findViewById(R.id.playlist_subheader);
        activePlaylistTitle = findViewById(R.id.active_playlist_title);
        backPlaylistsBtn = findViewById(R.id.btn_back_playlists);
        playAllPlaylistBtn = findViewById(R.id.btn_play_all_playlist);

        statsSummaryCard = findViewById(R.id.stats_summary_card);
        statsListeningTime = findViewById(R.id.stats_listening_time);
        statsTotalPlays = findViewById(R.id.stats_total_plays);
        statsTopArtist = findViewById(R.id.stats_top_artist);
        streamChipsScroll = findViewById(R.id.stream_chips_scroll);
        streamChipsRow = findViewById(R.id.stream_chips_row);
        cardHighlightRadio = findViewById(R.id.card_highlight_radio);
        cardHighlightPodcasts = findViewById(R.id.card_highlight_podcasts);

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
        tabLayout.addTab(tabLayout.newTab().setText("Radio"));
        tabLayout.addTab(tabLayout.newTab().setText("Podcasts"));
        tabLayout.addTab(tabLayout.newTab().setText("Folders"));
        tabLayout.addTab(tabLayout.newTab().setText("Albums"));
        tabLayout.addTab(tabLayout.newTab().setText("Artists"));
        tabLayout.addTab(tabLayout.newTab().setText("Recent"));
        tabLayout.addTab(tabLayout.newTab().setText("Stats"));

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                activePlaylist = null;
                activeGroup = null;
                activePodcast = null;
                updateStreamChipsVisibility();
                if (currentTab == TAB_RADIO && radioStations.isEmpty() && !"Saved".equals(activeRadioCategory)) {
                    loadRadioStationsAsync();
                } else if (currentTab == TAB_PODCASTS && podcastShows.isEmpty() && !"Subscribed".equals(activePodcastCategory)) {
                    loadPodcastsAsync();
                } else {
                    refreshDisplayedList();
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (activePlaylist != null || activeGroup != null || activePodcast != null) {
                    activePlaylist = null;
                    activeGroup = null;
                    activePodcast = null;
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
                if (currentTab == TAB_RADIO || (currentTab == TAB_PODCASTS && activePodcast == null)) {
                    uiHandler.removeCallbacks(streamSearchDebounce);
                    uiHandler.postDelayed(streamSearchDebounce, 450L);
                } else {
                    refreshDisplayedList();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        clearSearchBtn.setOnClickListener(v -> searchInput.setText(""));
        cardHighlightRadio.setOnClickListener(v -> {
            TabLayout.Tab t = tabLayout.getTabAt(TAB_RADIO);
            if (t != null) t.select();
        });
        cardHighlightPodcasts.setOnClickListener(v -> {
            TabLayout.Tab t = tabLayout.getTabAt(TAB_PODCASTS);
            if (t != null) t.select();
        });
        shuffleAllBtn.setOnClickListener(v -> shuffleAndPlayAll());
        refreshBtn.setOnClickListener(v -> {
            if (currentTab == TAB_RADIO) {
                loadRadioStationsAsync();
            } else if (currentTab == TAB_PODCASTS) {
                if (activePodcast != null) {
                    loadPodcastEpisodesAsync(activePodcast);
                } else {
                    loadPodcastsAsync();
                }
            } else if (checkAudioPermission()) {
                loadMusicAsync(true);
            } else {
                requestAudioPermission();
            }
        });
        sortBtn.setOnClickListener(v -> showSortDialog());
        newPlaylistBtn.setOnClickListener(v -> showCreatePlaylistDialog(null));
        settingsBtn.setOnClickListener(v -> showSettingsBottomSheet());

        activePlaylistTitle.setOnClickListener(v -> {
            if (currentTab == TAB_PLAYLISTS && activePlaylist != null) {
                showRenamePlaylistDialog(activePlaylist);
            }
        });

        backPlaylistsBtn.setOnClickListener(v -> {
            activePlaylist = null;
            activeGroup = null;
            activePodcast = null;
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
                if (activePlaylist != null || activeGroup != null || activePodcast != null) {
                    activePlaylist = null;
                    activeGroup = null;
                    activePodcast = null;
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

                        AudioModel song = new AudioModel(id, path, title, artist, album, albumId, durationMs, dateAdded, sizeBytes);
                        prefs.applyTagOverride(song);
                        loaded.add(song);
                    }
                }
            } catch (Exception ignored) {
            }

            uiHandler.post(() -> {
                loadingSpinner.setVisibility(View.GONE);
                hasLoadedOnce = true;
                rawAllSongs.clear();
                rawAllSongs.addAll(loaded);
                applyLibraryFilters();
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

    private void applyLibraryFilters() {
        long minDurationMs = prefs.getMinDurationSeconds() * 1000L;
        Set<String> hiddenFolders = prefs.getHiddenFolders();
        allSongs.clear();
        for (AudioModel s : rawAllSongs) {
            if (minDurationMs > 0 && s.getDurationMs() > 0 && s.getDurationMs() < minDurationMs) {
                continue;
            }
            if (!hiddenFolders.isEmpty() && hiddenFolders.contains(s.getFolderPath())) {
                continue;
            }
            allSongs.add(s);
        }
        MyMediaPlayer.setLibrarySongs(allSongs);
    }

    private void refreshDisplayedList() {
        updateStreamChipsVisibility();

        if (currentTab == TAB_RADIO) {
            showRadioTab();
            return;
        }
        if (currentTab == TAB_PODCASTS) {
            showPodcastsTab();
            return;
        }

        if (!checkAudioPermission()) {
            showPermissionState(false);
            return;
        }
        grantPermissionBtn.setVisibility(View.GONE);

        if (currentTab == TAB_PLAYLISTS && activePlaylist == null) {
            statsSummaryCard.setVisibility(View.GONE);
            showPlaylistsOverview();
            return;
        }
        if ((currentTab == TAB_FOLDERS || currentTab == TAB_ALBUMS || currentTab == TAB_ARTISTS) && activeGroup == null) {
            statsSummaryCard.setVisibility(View.GONE);
            showGroupsOverview(currentTab);
            return;
        }
        statsSummaryCard.setVisibility(currentTab == TAB_STATS ? View.VISIBLE : View.GONE);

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
        } else if (activeGroup != null) {
            playlistSubheader.setVisibility(View.VISIBLE);
            activePlaylistTitle.setText(activeGroup.getTitle());
            base.addAll(activeGroup.getSongs());
            sortSongsList(base);
        } else if (currentTab == TAB_RECENT) {
            playlistSubheader.setVisibility(View.GONE);
            Map<String, AudioModel> byPath = buildSongMap();
            for (String path : prefs.getRecentlyPlayedPaths()) {
                AudioModel match = byPath.get(path);
                if (match != null) {
                    base.add(match);
                }
            }
        } else if (currentTab == TAB_STATS) {
            playlistSubheader.setVisibility(View.GONE);
            base.addAll(buildTopPlayedSongsAndUpdateStatsCard());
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
            } else if (currentTab == TAB_STATS) {
                noMusicTextView.setText("Play some tracks to see your Most Played stats!");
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

    private void showPlaylistsOverview() {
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
    }

    private void showGroupsOverview(int tab) {
        playlistSubheader.setVisibility(View.GONE);
        int groupType = tab == TAB_FOLDERS
                ? LibraryGroupModel.TYPE_FOLDER
                : (tab == TAB_ALBUMS ? LibraryGroupModel.TYPE_ALBUM : LibraryGroupModel.TYPE_ARTIST);

        Map<String, ArrayList<AudioModel>> grouped = new LinkedHashMap<>();
        for (AudioModel s : allSongs) {
            String key = groupType == LibraryGroupModel.TYPE_FOLDER
                    ? s.getFolderPath()
                    : (groupType == LibraryGroupModel.TYPE_ALBUM ? s.getAlbum() : s.getArtist());
            ArrayList<AudioModel> bucket = grouped.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                grouped.put(key, bucket);
            }
            bucket.add(s);
        }

        String q = searchQuery.toLowerCase(Locale.getDefault());
        ArrayList<LibraryGroupModel> groupItems = new ArrayList<>();
        for (Map.Entry<String, ArrayList<AudioModel>> entry : grouped.entrySet()) {
            ArrayList<AudioModel> songs = entry.getValue();
            if (songs.isEmpty()) continue;
            AudioModel first = songs.get(0);
            String title = groupType == LibraryGroupModel.TYPE_FOLDER
                    ? first.getFolderName()
                    : entry.getKey();
            if (!q.isEmpty() && !title.toLowerCase(Locale.getDefault()).contains(q)) {
                continue;
            }
            String countLabel = songs.size() == 1 ? "1 track" : songs.size() + " tracks";
            String subtitle = groupType == LibraryGroupModel.TYPE_ALBUM
                    ? (first.getArtist() + " • " + countLabel)
                    : (groupType == LibraryGroupModel.TYPE_FOLDER ? (countLabel + " • " + entry.getKey()) : countLabel);
            groupItems.add(new LibraryGroupModel(groupType, entry.getKey(), title, subtitle, first, songs));
        }

        Collections.sort(groupItems, (a, b) -> a.getTitle().compareToIgnoreCase(b.getTitle()));

        if (recyclerView.getAdapter() != groupAdapter) {
            recyclerView.setAdapter(groupAdapter);
        }
        groupAdapter.updateGroups(groupItems);

        String unit = groupType == LibraryGroupModel.TYPE_FOLDER
                ? "folders"
                : (groupType == LibraryGroupModel.TYPE_ALBUM ? "albums" : "artists");
        songsCountText.setText(groupItems.size() + " " + unit);

        if (groupItems.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.VISIBLE);
            noMusicTextView.setText(R.string.no_songs_found);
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

    private void showSettingsBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_settings, null);
        dialog.setContentView(view);
        EdgeToEdgeHelper.applyBottomInsets(view);

        LinearLayout minDurRow = view.findViewById(R.id.setting_min_duration_row);
        TextView minDurValue = view.findViewById(R.id.setting_min_duration_value);
        LinearLayout hiddenFoldersRow = view.findViewById(R.id.setting_hidden_folders_row);
        TextView hiddenFoldersValue = view.findViewById(R.id.setting_hidden_folders_value);
        LinearLayout crossfadeRow = view.findViewById(R.id.setting_crossfade_row);
        TextView crossfadeValue = view.findViewById(R.id.setting_crossfade_value);
        SwitchMaterial dynamicThemeSwitch = view.findViewById(R.id.setting_dynamic_theme_switch);
        SwitchMaterial shakeSwitch = view.findViewById(R.id.setting_shake_skip_switch);
        LinearLayout exportBackupRow = view.findViewById(R.id.setting_export_backup_row);
        LinearLayout importBackupRow = view.findViewById(R.id.setting_import_backup_row);

        Runnable refreshLabels = () -> {
            int minSec = prefs.getMinDurationSeconds();
            minDurValue.setText(minSec <= 0 ? "Show all audio files" : "Hide clips shorter than " + minSec + " seconds");
            int hiddenCount = prefs.getHiddenFolders().size();
            hiddenFoldersValue.setText(hiddenCount == 1 ? "1 folder hidden" : hiddenCount + " folders hidden");
            int cf = prefs.getCrossfadeSeconds();
            crossfadeValue.setText(cf <= 0 ? "Off" : cf + " seconds smooth fade");
        };
        refreshLabels.run();

        dynamicThemeSwitch.setChecked(prefs.isDynamicThemeEnabled());
        dynamicThemeSwitch.setOnCheckedChangeListener((b, checked) -> prefs.setDynamicThemeEnabled(checked));

        shakeSwitch.setChecked(prefs.isShakeToSkipEnabled());
        shakeSwitch.setOnCheckedChangeListener((b, checked) -> prefs.setShakeToSkipEnabled(checked));

        exportBackupRow.setOnClickListener(v -> {
            dialog.dismiss();
            exportBackupLauncher.launch("music_player_pro_backup.json");
        });

        importBackupRow.setOnClickListener(v -> {
            dialog.dismiss();
            importBackupLauncher.launch(new String[]{"application/json", "*/*"});
        });

        minDurRow.setOnClickListener(v -> {
            String[] labels = {"Off (Show all)", "Under 15 seconds", "Under 30 seconds (Recommended)", "Under 60 seconds"};
            int[] values = {0, 15, 30, 60};
            int cur = prefs.getMinDurationSeconds();
            int checkedIdx = 2;
            for (int i = 0; i < values.length; i++) {
                if (values[i] == cur) {
                    checkedIdx = i;
                    break;
                }
            }
            new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                    .setTitle("Hide Short Audio Clips")
                    .setSingleChoiceItems(labels, checkedIdx, (d, which) -> {
                        prefs.setMinDurationSeconds(values[which]);
                        applyLibraryFilters();
                        refreshDisplayedList();
                        refreshLabels.run();
                        d.dismiss();
                    })
                    .show();
        });

        hiddenFoldersRow.setOnClickListener(v -> showHiddenFoldersDialog(refreshLabels));

        crossfadeRow.setOnClickListener(v -> {
            String[] labels = {"Off", "2 seconds", "3 seconds", "5 seconds"};
            int[] values = {0, 2, 3, 5};
            int cur = prefs.getCrossfadeSeconds();
            int checkedIdx = 0;
            for (int i = 0; i < values.length; i++) {
                if (values[i] == cur) {
                    checkedIdx = i;
                    break;
                }
            }
            new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                    .setTitle("Track Crossfade")
                    .setSingleChoiceItems(labels, checkedIdx, (d, which) -> {
                        prefs.setCrossfadeSeconds(values[which]);
                        refreshLabels.run();
                        d.dismiss();
                    })
                    .show();
        });

        dialog.show();
    }

    private void showHiddenFoldersDialog(Runnable onUpdated) {
        Map<String, String> folders = new LinkedHashMap<>();
        for (AudioModel s : rawAllSongs) {
            String fp = s.getFolderPath();
            if (!fp.isEmpty() && !folders.containsKey(fp)) {
                folders.put(fp, s.getFolderName() + " (" + fp + ")");
            }
        }
        if (folders.isEmpty()) {
            Toast.makeText(this, "No audio folders found yet", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] paths = folders.keySet().toArray(new String[0]);
        final String[] labels = folders.values().toArray(new String[0]);
        final boolean[] checked = new boolean[paths.length];
        Set<String> hidden = prefs.getHiddenFolders();
        for (int i = 0; i < paths.length; i++) {
            checked[i] = hidden.contains(paths[i]);
        }

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Select Folders to Hide")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Apply", (d, w) -> {
                    for (int i = 0; i < paths.length; i++) {
                        prefs.setFolderHidden(paths[i], checked[i]);
                    }
                    activeGroup = null;
                    applyLibraryFilters();
                    refreshDisplayedList();
                    if (onUpdated != null) onUpdated.run();
                })
                .setNegativeButton("Cancel", null)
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

    private void showEditTagsDialog(AudioModel song) {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText titleInput = new EditText(this);
        titleInput.setHint("Song Title");
        titleInput.setText(song.getTitle());
        titleInput.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        titleInput.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));

        EditText artistInput = new EditText(this);
        artistInput.setHint("Artist");
        artistInput.setText(song.getArtist());
        artistInput.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        artistInput.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));

        EditText albumInput = new EditText(this);
        albumInput.setHint("Album");
        albumInput.setText(song.getAlbum());
        albumInput.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        albumInput.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));

        container.addView(titleInput);
        container.addView(artistInput);
        container.addView(albumInput);

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Edit Song Info")
                .setView(container)
                .setPositiveButton("Save", (d, w) -> {
                    String newTitle = titleInput.getText().toString().trim();
                    String newArtist = artistInput.getText().toString().trim();
                    String newAlbum = albumInput.getText().toString().trim();
                    if (newTitle.isEmpty()) newTitle = song.getTitle();
                    if (newArtist.isEmpty()) newArtist = "Unknown Artist";
                    if (newAlbum.isEmpty()) newAlbum = "Unknown Album";

                    prefs.saveSongTagOverride(song.getPath(), newTitle, newArtist, newAlbum);
                    song.setTitle(newTitle);
                    song.setArtist(newArtist);
                    song.setAlbum(newAlbum);

                    AudioModel active = MyMediaPlayer.getCurrentSong();
                    if (active != null && active.getPath().equals(song.getPath())) {
                        active.setTitle(newTitle);
                        active.setArtist(newArtist);
                        active.setAlbum(newAlbum);
                        updateMiniPlayerUI();
                    }
                    refreshDisplayedList();
                    Toast.makeText(this, "Song info updated", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setSongAsRingtone(AudioModel song) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                    .setTitle("Allow Modify System Settings")
                    .setMessage("To set a song as your ringtone, please allow Modify System Settings for Music Player Pro.")
                    .setPositiveButton("Open Settings", (d, w) -> {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                        intent.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        Uri uri = song.getContentUri();
        if (uri == null) {
            Toast.makeText(this, "Cannot set this track as ringtone", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, uri);
            Toast.makeText(this, "\"" + song.getTitle() + "\" set as ringtone", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Unable to set ringtone on this device", Toast.LENGTH_SHORT).show();
        }
    }

    private void showSongDetailsDialog(AudioModel song) {
        String info = "Title: " + song.getTitle()
                + "\nArtist: " + song.getArtist()
                + "\nAlbum: " + song.getAlbum()
                + "\nFolder: " + song.getFolderName()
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
        if (song.isRemoteUrl()) {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, song.getTitle());
            share.putExtra(Intent.EXTRA_TEXT, song.getTitle() + " (" + song.getArtist() + ")\n" + song.getPath());
            startActivity(Intent.createChooser(share, "Share " + song.getTitle()));
            return;
        }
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
        boolean isFav;
        if (song.isLiveStream()) {
            isFav = prefs.toggleSavedRadio(song);
            Toast.makeText(this, isFav ? "Station saved" : "Station removed", Toast.LENGTH_SHORT).show();
            if ("Saved".equals(activeRadioCategory)) {
                refreshDisplayedList();
            } else {
                songAdapter.notifyItemChanged(position);
            }
            return;
        }
        isFav = prefs.toggleFavorite(song.getPath());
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
        if (!song.isRemoteUrl()) {
            options.add("Add to Playlist");
            if (currentTab == TAB_PLAYLISTS && activePlaylist != null) {
                options.add("Remove from Playlist");
            }
            options.add("Edit Song Info");
            options.add("Set as Ringtone");
        }
        options.add("Share Track");
        options.add("Track Details");
        if (!song.isRemoteUrl()) {
            options.add("Delete from Device");
        }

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
                        case "Edit Song Info":
                            showEditTagsDialog(song);
                            break;
                        case "Set as Ringtone":
                            setSongAsRingtone(song);
                            break;
                        case "Share Track":
                            shareSong(song);
                            break;
                        case "Track Details":
                            showSongDetailsDialog(song);
                            break;
                        case "Delete from Device":
                            confirmDeleteSong(song);
                            break;
                    }
                })
                .show();
    }

    private ArrayList<AudioModel> buildTopPlayedSongsAndUpdateStatsCard() {
        Map<String, Integer> counts = prefs.getAllSongPlayCounts();
        Map<String, AudioModel> byPath = buildSongMap();
        ArrayList<AudioModel> played = new ArrayList<>();
        Map<String, Integer> artistTotals = new HashMap<>();

        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            AudioModel song = byPath.get(e.getKey());
            if (song != null && e.getValue() > 0) {
                played.add(song);
                String artist = song.getArtist();
                Integer prev = artistTotals.get(artist);
                artistTotals.put(artist, (prev != null ? prev : 0) + e.getValue());
            }
        }
        Collections.sort(played, (a, b) -> Integer.compare(
                prefs.getSongPlayCount(b.getPath()), prefs.getSongPlayCount(a.getPath())));
        if (played.size() > 25) {
            played = new ArrayList<>(played.subList(0, 25));
        }

        long totalMinutes = prefs.getTotalListeningMillis() / 60_000L;
        long hours = totalMinutes / 60L;
        long mins = totalMinutes % 60L;
        statsListeningTime.setText(hours > 0 ? (hours + "h " + mins + "m") : (mins + "m"));
        statsTotalPlays.setText(String.valueOf(prefs.getPlayCount()));

        String topArtist = "—";
        int bestArtistCount = 0;
        for (Map.Entry<String, Integer> e : artistTotals.entrySet()) {
            if (e.getValue() > bestArtistCount) {
                bestArtistCount = e.getValue();
                topArtist = e.getKey();
            }
        }
        statsTopArtist.setText(topArtist);
        return played;
    }

    private void confirmDeleteSong(AudioModel song) {
        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Delete Track")
                .setMessage("Permanently delete \"" + song.getTitle() + "\" from your device?")
                .setPositiveButton("Delete", (d, w) -> deleteSongFromDevice(song))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteSongFromDevice(AudioModel song) {
        Uri uri = song.getContentUri();
        if (uri == null) {
            Toast.makeText(this, "Cannot delete this file", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingDeleteSong = song;
            try {
                PendingIntent pi = MediaStore.createDeleteRequest(
                        getContentResolver(), Collections.singletonList(uri));
                deleteLauncher.launch(new IntentSenderRequest.Builder(pi.getIntentSender()).build());
            } catch (Exception e) {
                pendingDeleteSong = null;
                Toast.makeText(this, "Unable to delete track", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        try {
            int rows = getContentResolver().delete(uri, null, null);
            File f = new File(song.getPath());
            boolean fileDeleted = !f.exists() || f.delete();
            if (rows > 0 || fileDeleted) {
                handleSongDeletedFromStore(song);
            } else {
                Toast.makeText(this, "Unable to delete track", Toast.LENGTH_SHORT).show();
            }
        } catch (SecurityException se) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && se instanceof RecoverableSecurityException) {
                pendingDeleteSong = song;
                IntentSender sender = ((RecoverableSecurityException) se).getUserAction().getActionIntent().getIntentSender();
                deleteLauncher.launch(new IntentSenderRequest.Builder(sender).build());
            } else {
                Toast.makeText(this, "Permission denied to delete file", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void handleSongDeletedFromStore(AudioModel song) {
        AudioModel current = MyMediaPlayer.getCurrentSong();
        boolean wasCurrent = current != null && current.getPath().equals(song.getPath());
        MyMediaPlayer.removeSongByPath(song.getPath());
        if (wasCurrent) {
            if (MyMediaPlayer.getQueue().isEmpty()) {
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_STOP);
            } else {
                MusicPlaybackService.playIndex(this, MyMediaPlayer.currentIndex);
            }
        }
        rawAllSongs.remove(song);
        applyLibraryFilters();
        refreshDisplayedList();
        updateMiniPlayerUI();
        Toast.makeText(this, "Deleted \"" + song.getTitle() + "\"", Toast.LENGTH_SHORT).show();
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

    // GroupClickListener callback
    @Override
    public void onGroupClicked(LibraryGroupModel group) {
        activeGroup = group;
        refreshDisplayedList();
    }

    private void openPlayerActivity() {
        Intent intent = new Intent(this, MusicPlayerActivity.class);
        startActivity(intent);
    }

    private void maybeRequestInAppReview() {
        if (reviewAttemptedThisSession) return;
        if (prefs.getPlayCount() < 5) return;
        long thirtyDaysMs = 30L * 24 * 60 * 60 * 1000;
        if ((System.currentTimeMillis() - prefs.getLastReviewPromptMs()) < thirtyDaysMs) return;

        reviewAttemptedThisSession = true;
        try {
            ReviewManager manager = ReviewManagerFactory.create(this);
            Task<ReviewInfo> request = manager.requestReviewFlow();
            request.addOnCompleteListener(task -> {
                if (task.isSuccessful() && !isFinishing()) {
                    ReviewInfo reviewInfo = task.getResult();
                    prefs.markReviewPrompted();
                    manager.launchReviewFlow(MainActivity.this, reviewInfo);
                }
            });
        } catch (Exception ignored) {
        }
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

    // Radio & Podcasts Streaming UI
    private void updateStreamChipsVisibility() {
        cardHighlightRadio.setAlpha(currentTab == TAB_RADIO ? 1.0f : 0.85f);
        cardHighlightPodcasts.setAlpha(currentTab == TAB_PODCASTS ? 1.0f : 0.85f);
        if (currentTab != TAB_RADIO && (currentTab != TAB_PODCASTS || activePodcast != null)) {
            streamChipsScroll.setVisibility(View.GONE);
            return;
        }
        streamChipsScroll.setVisibility(View.VISIBLE);
        streamChipsRow.removeAllViews();

        String[] labels = currentTab == TAB_RADIO
                ? new String[]{"India", "Hindi", "Bollywood", "Lo-Fi", "Punjabi", "News", "Saved", "+ URL"}
                : new String[]{"Hindi", "Technology", "Stories", "Business", "Comedy", "Science", "Subscribed"};
        String selected = currentTab == TAB_RADIO ? activeRadioCategory : activePodcastCategory;

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (14 * density);
        int padV = (int) (6 * density);
        int marginEnd = (int) (8 * density);

        for (String label : labels) {
            TextView pill = new TextView(this);
            pill.setText(label);
            pill.setTextSize(12f);
            boolean isSelected = label.equals(selected);
            pill.setTextColor(ContextCompat.getColor(this,
                    isSelected ? R.color.white : R.color.text_secondary));
            pill.setBackgroundResource(isSelected ? R.drawable.bg_play_circle : R.drawable.bg_album_art);
            if (isSelected) {
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setColor(ContextCompat.getColor(this, R.color.accent_primary));
                gd.setCornerRadius(16 * density);
                pill.setBackground(gd);
            } else {
                android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                gd.setColor(ContextCompat.getColor(this, R.color.bg_surface_elevated));
                gd.setCornerRadius(16 * density);
                pill.setBackground(gd);
            }
            pill.setPadding(padH, padV, padH, padV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(marginEnd);
            pill.setLayoutParams(lp);

            pill.setOnClickListener(v -> {
                if (currentTab == TAB_RADIO) {
                    if ("+ URL".equals(label)) {
                        showAddCustomRadioDialog();
                        return;
                    }
                    activeRadioCategory = label;
                    updateStreamChipsVisibility();
                    if ("Saved".equals(label)) {
                        refreshDisplayedList();
                    } else {
                        loadRadioStationsAsync();
                    }
                } else {
                    activePodcastCategory = label;
                    activePodcast = null;
                    updateStreamChipsVisibility();
                    if ("Subscribed".equals(label)) {
                        refreshDisplayedList();
                    } else {
                        loadPodcastsAsync();
                    }
                }
            });
            streamChipsRow.addView(pill);
        }
    }

    private void triggerStreamLoadForCurrentTab() {
        if (currentTab == TAB_RADIO) {
            if ("Saved".equals(activeRadioCategory)) {
                refreshDisplayedList();
            } else {
                loadRadioStationsAsync();
            }
        } else if (currentTab == TAB_PODCASTS && activePodcast == null) {
            if ("Subscribed".equals(activePodcastCategory)) {
                refreshDisplayedList();
            } else {
                loadPodcastsAsync();
            }
        }
    }

    private void loadRadioStationsAsync() {
        isLoadingStreams = true;
        loadingSpinner.setVisibility(View.VISIBLE);
        emptyStateContainer.setVisibility(View.GONE);
        final String query = searchQuery;
        final String category = activeRadioCategory;

        ioExecutor.execute(() -> {
            ArrayList<AudioModel> fetched = null;
            String error = null;
            try {
                fetched = RadioRepository.fetchStations(query, category);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final ArrayList<AudioModel> finalList = fetched;
            final String finalError = error;
            uiHandler.post(() -> {
                isLoadingStreams = false;
                loadingSpinner.setVisibility(View.GONE);
                if (finalList != null) {
                    radioStations.clear();
                    radioStations.addAll(finalList);
                } else if (currentTab == TAB_RADIO) {
                    Toast.makeText(MainActivity.this,
                            "Unable to load radio (" + (finalError != null ? finalError : "Check internet") + ")",
                            Toast.LENGTH_SHORT).show();
                }
                if (currentTab == TAB_RADIO) {
                    refreshDisplayedList();
                }
            });
        });
    }

    private void showRadioTab() {
        statsSummaryCard.setVisibility(View.GONE);
        playlistSubheader.setVisibility(View.GONE);
        grantPermissionBtn.setVisibility(View.GONE);
        if (recyclerView.getAdapter() != songAdapter) {
            recyclerView.setAdapter(songAdapter);
        }

        displayedSongs.clear();
        if ("Saved".equals(activeRadioCategory)) {
            String q = searchQuery.toLowerCase(Locale.getDefault());
            for (AudioModel s : prefs.getSavedRadioStations()) {
                if (q.isEmpty() || s.getTitle().toLowerCase(Locale.getDefault()).contains(q)) {
                    displayedSongs.add(s);
                }
            }
        } else {
            displayedSongs.addAll(radioStations);
        }

        songAdapter.updateSongs(displayedSongs);
        songsCountText.setText(displayedSongs.size() + " radio stations");

        if (isLoadingStreams) {
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.GONE);
        } else if (displayedSongs.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.VISIBLE);
            noMusicTextView.setText("Saved".equals(activeRadioCategory)
                    ? "No saved radio stations yet. Tap heart on any station!"
                    : "No stations loaded. Check internet or tap Refresh.");
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            emptyStateContainer.setVisibility(View.GONE);
        }
    }

    private void showAddCustomRadioDialog() {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad / 2, pad, 0);

        EditText nameInput = new EditText(this);
        nameInput.setHint("Station Name (e.g. My Lo-Fi Radio)");
        nameInput.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        nameInput.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));

        EditText urlInput = new EditText(this);
        urlInput.setHint("Stream URL (https://...)");
        urlInput.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        urlInput.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));

        container.addView(nameInput);
        container.addView(urlInput);

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Add Custom Radio URL")
                .setView(container)
                .setPositiveButton("Save & Play", (d, w) -> {
                    String name = nameInput.getText().toString().trim();
                    String url = urlInput.getText().toString().trim();
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        Toast.makeText(this, "Enter a valid http/https stream URL", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (name.isEmpty()) name = "Custom Radio";
                    AudioModel station = AudioModel.createStream(
                            url, name, "Custom Stream", "Live Radio", "", 0L, true);
                    if (!prefs.isRadioSaved(url)) {
                        prefs.toggleSavedRadio(station);
                    }
                    activeRadioCategory = "Saved";
                    refreshDisplayedList();
                    ArrayList<AudioModel> q = new ArrayList<>();
                    q.add(station);
                    MyMediaPlayer.setQueue(q, 0);
                    MusicPlaybackService.playIndex(this, 0);
                    openPlayerActivity();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadPodcastsAsync() {
        isLoadingStreams = true;
        loadingSpinner.setVisibility(View.VISIBLE);
        emptyStateContainer.setVisibility(View.GONE);
        final String query = searchQuery.isEmpty() ? activePodcastCategory : searchQuery;

        ioExecutor.execute(() -> {
            ArrayList<PodcastShowModel> fetched = null;
            String error = null;
            try {
                fetched = PodcastRepository.searchPodcasts(query);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final ArrayList<PodcastShowModel> finalList = fetched;
            final String finalError = error;
            uiHandler.post(() -> {
                isLoadingStreams = false;
                loadingSpinner.setVisibility(View.GONE);
                if (finalList != null) {
                    podcastShows.clear();
                    podcastShows.addAll(finalList);
                } else if (currentTab == TAB_PODCASTS) {
                    Toast.makeText(MainActivity.this,
                            "Unable to load podcasts (" + (finalError != null ? finalError : "Check internet") + ")",
                            Toast.LENGTH_SHORT).show();
                }
                if (currentTab == TAB_PODCASTS) {
                    refreshDisplayedList();
                }
            });
        });
    }

    private void loadPodcastEpisodesAsync(PodcastShowModel show) {
        isLoadingStreams = true;
        loadingSpinner.setVisibility(View.VISIBLE);
        emptyStateContainer.setVisibility(View.GONE);
        podcastEpisodes.clear();

        ioExecutor.execute(() -> {
            ArrayList<AudioModel> fetched = null;
            String error = null;
            try {
                fetched = PodcastRepository.fetchEpisodes(show);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final ArrayList<AudioModel> finalList = fetched;
            final String finalError = error;
            uiHandler.post(() -> {
                isLoadingStreams = false;
                loadingSpinner.setVisibility(View.GONE);
                if (finalList != null) {
                    podcastEpisodes.addAll(finalList);
                } else if (currentTab == TAB_PODCASTS) {
                    Toast.makeText(MainActivity.this,
                            "Failed to load episodes (" + (finalError != null ? finalError : "Check internet") + ")",
                            Toast.LENGTH_SHORT).show();
                }
                if (currentTab == TAB_PODCASTS) {
                    refreshDisplayedList();
                }
            });
        });
    }

    private void showPodcastsTab() {
        statsSummaryCard.setVisibility(View.GONE);
        grantPermissionBtn.setVisibility(View.GONE);

        if (activePodcast != null) {
            playlistSubheader.setVisibility(View.VISIBLE);
            activePlaylistTitle.setText(activePodcast.getTitle());
            if (recyclerView.getAdapter() != songAdapter) {
                recyclerView.setAdapter(songAdapter);
            }
            displayedSongs.clear();
            String q = searchQuery.toLowerCase(Locale.getDefault());
            for (AudioModel ep : podcastEpisodes) {
                if (q.isEmpty() || ep.getTitle().toLowerCase(Locale.getDefault()).contains(q)) {
                    displayedSongs.add(ep);
                }
            }
            songAdapter.updateSongs(displayedSongs);
            songsCountText.setText(displayedSongs.size() + " episodes");

            if (isLoadingStreams) {
                recyclerView.setVisibility(View.GONE);
                emptyStateContainer.setVisibility(View.GONE);
            } else if (displayedSongs.isEmpty()) {
                recyclerView.setVisibility(View.GONE);
                emptyStateContainer.setVisibility(View.VISIBLE);
                noMusicTextView.setText("No episodes found in this podcast feed.");
            } else {
                recyclerView.setVisibility(View.VISIBLE);
                emptyStateContainer.setVisibility(View.GONE);
            }
            return;
        }

        playlistSubheader.setVisibility(View.GONE);
        if (recyclerView.getAdapter() != podcastShowAdapter) {
            recyclerView.setAdapter(podcastShowAdapter);
        }

        ArrayList<PodcastShowModel> showsToShow = new ArrayList<>();
        if ("Subscribed".equals(activePodcastCategory)) {
            String q = searchQuery.toLowerCase(Locale.getDefault());
            for (PodcastShowModel p : prefs.getSubscribedPodcasts()) {
                if (q.isEmpty() || p.getTitle().toLowerCase(Locale.getDefault()).contains(q)) {
                    showsToShow.add(p);
                }
            }
        } else {
            showsToShow.addAll(podcastShows);
        }

        podcastShowAdapter.updateShows(showsToShow);
        songsCountText.setText(showsToShow.size() + " podcasts");

        if (isLoadingStreams) {
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.GONE);
        } else if (showsToShow.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            emptyStateContainer.setVisibility(View.VISIBLE);
            noMusicTextView.setText("Subscribed".equals(activePodcastCategory)
                    ? "No subscribed podcasts yet. Tap heart on any show!"
                    : "No podcasts loaded. Check internet or search another topic.");
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            emptyStateContainer.setVisibility(View.GONE);
        }
    }

    @Override
    public void onPodcastClicked(PodcastShowModel show) {
        activePodcast = show;
        updateStreamChipsVisibility();
        loadPodcastEpisodesAsync(show);
    }

    @Override
    public void onPodcastSubscribeToggled(PodcastShowModel show, int position) {
        boolean sub = prefs.togglePodcastSubscription(show);
        Toast.makeText(this, sub ? "Subscribed to " + show.getTitle() : "Unsubscribed", Toast.LENGTH_SHORT).show();
        if ("Subscribed".equals(activePodcastCategory)) {
            refreshDisplayedList();
        } else {
            podcastShowAdapter.notifyItemChanged(position);
        }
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
        noMusicTextView.setText(R.string.permission_rationale);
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
            maybeRequestInAppReview();
        } else if (currentTab == TAB_RADIO || currentTab == TAB_PODCASTS) {
            refreshDisplayedList();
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
