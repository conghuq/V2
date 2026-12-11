package com.example.asr

import android.content.Context
import android.os.StatFs
import android.util.Log
import com.example.model.CaptionLanguage
import com.example.model.ModelDownloadState
import com.example.model.SupportedLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "VoskModelManager"

class VoskModelManager(private val context: Context) {

    private val modelsRootDir: File by lazy {
        File(context.filesDir, "vosk_models").apply { mkdirs() }
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** Only one download/extract at a time: two concurrent installs raced on `downloadState`. */
    private val installMutex = Mutex()

    private val _installedLanguages = MutableStateFlow<Set<String>>(emptySet())
    val installedLanguages: StateFlow<Set<String>> = _installedLanguages.asStateFlow()

    private val _downloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    init {
        refreshInstalledModels()
    }

    fun refreshInstalledModels() {
        val installed = SupportedLanguages.all
            .filter { isModelInstalled(it.code) }
            .map { it.code }
            .toSet()
        _installedLanguages.value = installed
    }

    fun isModelInstalled(languageCode: String): Boolean {
        val dir = getModelDirectory(languageCode) ?: return false
        return dir.exists() && dir.isDirectory &&
            (File(dir, "am").exists() || File(dir, "conf").exists() || File(dir, "graph").exists())
    }

    fun getModelDirectory(languageCode: String): File? {
        val lang = SupportedLanguages.byCodeOrNull(languageCode) ?: return null
        val langDir = File(modelsRootDir, lang.code)
        if (!langDir.exists()) return null

        if (File(langDir, "conf").exists() || File(langDir, "am").exists()) {
            return langDir
        }

        val nested = langDir.listFiles()?.firstOrNull { child ->
            child.isDirectory && (File(child, "conf").exists() || File(child, "am").exists())
        }
        return nested
    }

    suspend fun downloadAndInstallModel(language: CaptionLanguage) = installMutex.withLock {
        withContext(Dispatchers.IO) {
            if (isModelInstalled(language.code)) {
                _downloadState.value = ModelDownloadState.Ready(language.code)
                return@withContext
            }

            val requiredBytes = (language.approxSizeMb + 40L) * 1024L * 1024L
            if (availableBytes() < requiredBytes) {
                _downloadState.value = ModelDownloadState.Failed(
                    language.code,
                    "Không đủ dung lượng trống (cần khoảng ${requiredBytes / (1024 * 1024)} MB)"
                )
                return@withContext
            }

            val zipFile = File(context.cacheDir, "${language.voskModelId}.zip")
            val targetDir = File(modelsRootDir, language.code)
            val tempExtractDir = File(modelsRootDir, "${language.code}_tmp")

            try {
                _downloadState.value = ModelDownloadState.Downloading(language.code, 0)
                val request = Request.Builder()
                    .url(language.voskDownloadUrl)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}: Không thể tải gói ngôn ngữ ${language.displayNameVi}")
                    }
                    val body = response.body ?: throw IllegalStateException("Phản hồi tải gói rỗng")
                    val contentLength = body.contentLength().takeIf { it > 0 }
                        ?: (language.approxSizeMb * 1024L * 1024L)

                    body.byteStream().use { input ->
                        FileOutputStream(zipFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastPercent = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val percent = ((downloaded * 100L) / contentLength).toInt().coerceIn(0, 99)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    _downloadState.value = ModelDownloadState.Downloading(language.code, percent)
                                }
                            }
                            output.flush()
                        }
                    }
                }

                _downloadState.value = ModelDownloadState.Extracting(language.code)
                tempExtractDir.deleteRecursively()
                tempExtractDir.mkdirs()

                ZipSafeExtractor.extract(zipFile, tempExtractDir)

                // Normalize nested single-directory Vosk archive structure
                val children = tempExtractDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
                val sourceRoot = if (children.size == 1 && !File(tempExtractDir, "conf").exists()) {
                    children.first()
                } else {
                    tempExtractDir
                }

                targetDir.deleteRecursively()
                if (!sourceRoot.renameTo(targetDir)) {
                    sourceRoot.copyRecursively(targetDir, overwrite = true)
                    tempExtractDir.deleteRecursively()
                } else {
                    tempExtractDir.deleteRecursively()
                }

                if (!isModelInstalled(language.code)) {
                    throw IllegalStateException("Gói mô hình giải nén không hợp lệ")
                }

                refreshInstalledModels()
                _downloadState.value = ModelDownloadState.Ready(language.code)
            } catch (e: CancellationException) {
                tempExtractDir.deleteRecursively()
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to install Vosk model for ${language.code}", e)
                tempExtractDir.deleteRecursively()
                _downloadState.value = ModelDownloadState.Failed(
                    language.code,
                    e.localizedMessage ?: "Lỗi tải gói offline ${language.displayNameVi}"
                )
            } finally {
                if (zipFile.exists()) {
                    zipFile.delete()
                }
            }
        }
    }

    suspend fun deleteModel(languageCode: String) {
        withContext(Dispatchers.IO) {
            File(modelsRootDir, languageCode).deleteRecursively()
            refreshInstalledModels()
            if (_downloadState.value is ModelDownloadState.Ready || _downloadState.value is ModelDownloadState.Failed) {
                _downloadState.value = ModelDownloadState.Idle
            }
        }
    }

    fun resetDownloadState() {
        _downloadState.value = ModelDownloadState.Idle
    }

    private fun availableBytes(): Long = runCatching {
        val stat = StatFs(modelsRootDir.absolutePath)
        stat.availableBlocksLong * stat.blockSizeLong
    }.getOrDefault(Long.MAX_VALUE)

}
