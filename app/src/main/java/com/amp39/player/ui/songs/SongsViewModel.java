package com.amp39.player.ui.songs;

import android.app.Activity;
import android.app.Application;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.amp39.player.data.model.Song;
import com.amp39.player.data.repository.MusicRepository;
import java.util.List;

public class SongsViewModel extends AndroidViewModel {

    private final MusicRepository repository;
    private LiveData<List<Song>> songs;

    public SongsViewModel(Application app) {
        super(app);
        repository = MusicRepository.getInstance(app);
        songs = repository.getAllSongs();
    }

    public LiveData<List<Song>> getSongs() { return songs; }

    /** Solo escanea si la carpeta aún no ha tenido su primer escaneo. */
    public void scanIfNeeded(String folderUri) {
        repository.scanIfNeeded(folderUri);
    }

    /** El resultado llega desde un hilo en segundo plano. */
    public void scanFolder(String folderUri, MusicRepository.Callback<List<Song>> callback) {
        repository.scanFolder(folderUri, callback);
    }

    public void updateSongCover(Song song, String coverPath) {
        repository.updateSongCover(song, coverPath);
    }

    public void updateSongCover(Song song, String coverPath,
                                MusicRepository.CoverUpdateCallback callback) {
        repository.updateSongCover(song, coverPath, callback);
    }

    public void updateSongCover(Song song, String coverPath, boolean writeToFile,
                                MusicRepository.CoverUpdateCallback callback) {
        repository.updateSongCover(song, coverPath, writeToFile, callback);
    }

    public androidx.lifecycle.LiveData<com.amp39.player.data.model.Song> getSongByIdLive(long id) {
        return repository.getSongByIdLive(id);
    }

    public String getExpectedCoverPath(long songId) {
        return repository.getExpectedCoverPath(songId);
    }

    public void toggleFavorite(Song song) {
        repository.toggleFavorite(song);
    }

    public void setFavorite(Song song, boolean state) {
        repository.setFavorite(song, state);
    }

    public void updateCustomTitle(Song song, String newTitle, Activity activity) {
        updateCustomTitle(song, newTitle, activity, true);
    }

    public void updateCustomTitle(Song song, String newTitle, Activity activity, boolean writeToFile) {
        repository.updateCustomTitle(song, newTitle, activity, writeToFile,
            new com.amp39.player.utils.TagWriter.Result() {
                public void onSuccess() {}
                public void onError(String msg) {
                    android.util.Log.w("SongsVM", "Title tag write failed: " + msg);
                    android.widget.Toast.makeText(getApplication(), msg, android.widget.Toast.LENGTH_LONG).show();
                }
            });
    }

    public void deleteSong(Song song, boolean deleteFile,
                           com.amp39.player.data.repository.MusicRepository.Callback<Boolean> cb) {
        repository.deleteSong(song, deleteFile, cb);
    }
}
