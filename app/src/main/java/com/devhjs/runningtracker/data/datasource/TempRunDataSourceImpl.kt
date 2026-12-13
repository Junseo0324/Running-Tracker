package com.devhjs.runningtracker.data.datasource

import android.content.Context
import com.devhjs.runningtracker.data.local.TempRunState
import com.devhjs.runningtracker.data.mapper.toDomain
import com.devhjs.runningtracker.data.mapper.toTempRunState
import com.devhjs.runningtracker.domain.datasource.ArchivedCheckpointException
import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.model.RunCheckpoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TempRunDataSourceImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : TempRunDataSource {
    private val file get() = File(context.filesDir, "temp_run_state.json")

    override suspend fun persistState(checkpoint: RunCheckpoint) = withContext(Dispatchers.IO) {
        val bytes = Json.encodeToString(checkpoint.toTempRunState()).toByteArray()
        file.writeAtomically { it.write(bytes) }
    }

    override suspend fun restoreState(): RunCheckpoint? = withContext(Dispatchers.IO) {
        val source = file
        if (!source.exists()) return@withContext null
        val contents = source.readText()
        try {
            Json.decodeFromString<TempRunState>(contents).toDomain()
        } catch (invalid: IllegalArgumentException) {
            // 손상된 파일이나 미래 버전 파일을 새 운동으로 덮어쓰지 않는다.
            val backup = File.createTempFile("unreadable_run_", ".json", context.noBackupFilesDir)
            if (!source.renameTo(backup)) {
                backup.delete()
                throw IOException("Cannot preserve unreadable checkpoint")
            }
            // 직렬화 예외 메시지에 포함될 수 있는 위치 정보는 로그에 남기지 않는다.
            throw ArchivedCheckpointException()
        }
    }

    override suspend fun clearData() = withContext(Dispatchers.IO) {
        val target = file
        target.pending.deleteIfPresent()
        target.deleteIfPresent()
    }
}

private val File.pending get() = File(parentFile, "$name.new")

private fun File.deleteIfPresent() {
    if (exists() && !delete()) throw IOException("Cannot delete checkpoint")
}

// 같은 디렉터리에서 동기화가 끝난 파일만 rename으로 교체한다.
// 프로세스가 중간에 종료돼도 읽을 때는 .new 파일을 무시한다.
internal fun File.writeAtomically(write: (OutputStream) -> Unit) {
    val staging = pending
    try {
        staging.outputStream().use {
            write(it)
            it.fd.sync()
        }
        if (!staging.renameTo(this)) throw IOException("Cannot replace checkpoint")
    } finally {
        staging.delete()
    }
}
