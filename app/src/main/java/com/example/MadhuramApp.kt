package com.example

import android.app.Application
import com.example.audio.BluetoothAudioRouter
import com.example.audio.OfflineAudioManager
import com.example.audio.PlaybackController
import com.example.data.MadhuramDatabase
import com.example.data.MusicRepository
import com.example.data.PrefsRepository

class MadhuramApp : Application() {

    lateinit var database: MadhuramDatabase
        private set

    lateinit var prefsRepository: PrefsRepository
        private set

    lateinit var musicRepository: MusicRepository
        private set

    lateinit var offlineAudioManager: OfflineAudioManager
        private set

    lateinit var bluetoothRouter: BluetoothAudioRouter
        private set

    lateinit var playbackController: PlaybackController
        private set

    override fun onCreate() {
        super.onCreate()
        database = MadhuramDatabase.getInstance(this)
        prefsRepository = PrefsRepository(this)
        musicRepository = MusicRepository(this, database.dao(), prefsRepository)
        offlineAudioManager = OfflineAudioManager(this, musicRepository)
        bluetoothRouter = BluetoothAudioRouter(this)
        playbackController = PlaybackController(
            context = this,
            bluetoothRouter = bluetoothRouter,
            prefsRepository = prefsRepository,
            musicRepository = musicRepository,
            offlineAudioManager = offlineAudioManager
        )
    }
}
