package com.shanshi.androidmemeclassifier

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.shanshi.androidmemeclassifier.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainViewModel : ViewModel() {

    val folders = mutableListOf<Folder>()
    var selectedUri: String? = null
    var initialized = false
    var searchMode = false
    var searchKeyword = ""
    val imageCache = mutableMapOf<String, List<Uri>>()
    val executor: ExecutorService = Executors.newFixedThreadPool(3)
    val mainHandler = Handler(Looper.getMainLooper())

    private val _recordedPaths = MutableLiveData<Set<String>>(emptySet())
    val recordedPaths: LiveData<Set<String>> = _recordedPaths
    private var recordedPathsLoaded = false

    suspend fun ensureRecordedPaths(context: Context) {
        if (!recordedPathsLoaded) {
            reloadRecordedPaths(context)
        }
    }

    suspend fun reloadRecordedPaths(context: Context) {
        val paths = AppDatabase.get(context).imageSearchRelationDao().allRecordedFilePaths()
        recordedPathsLoaded = true
        _recordedPaths.value = paths.toHashSet()
    }

    fun markRecorded(filePath: String) {
        _recordedPaths.value = (_recordedPaths.value ?: emptySet()) + filePath
    }

    fun markFolderImagesDeleted(context: Context, folderUri: String) {
        viewModelScope.launch {
            val imageUris = withContext(Dispatchers.IO) {
                MediaUtils.loadFolderImages(context, Uri.parse(folderUri))
            }
            val filePaths = imageUris.map { it.toString() }
            val dao = AppDatabase.get(context).imageSearchRelationDao()
            val now = System.currentTimeMillis()
            filePaths.chunked(500).forEach { chunk ->
                dao.markDeletedByFilePaths(chunk, now)
            }
            reloadRecordedPaths(context)
        }
    }

    override fun onCleared() {
        executor.shutdownNow()
    }
}
