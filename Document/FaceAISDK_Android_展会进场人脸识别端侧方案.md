# FaceAISDK Android 展会进场人脸识别端侧方案

> 适用场景：展会入口工作人员使用 Android App 进行单人依次进场人脸识别。  
> 重点目标：App 进入后持续拉取后端人脸图片；识别页面持续运行；新图片入库后可实时参与识别；识别成功后抓拍低质量图片并转 Base64 上报。

---

## 1. 需求拆解

Android 端需要实现以下能力：

1. App 启动后自动拉取后端人脸图片库。
2. 每 30 秒拉取一次，持续运行。
3. 首页有两个按钮：
   - 清除人脸数据。
   - 打开人脸识别。
4. 打开识别页后，一个一个人进行识别。
5. 识别成功后：
   - 页面提示识别成功。
   - 抓拍当前识别画面。
   - 将抓拍图片压缩为低质量 JPEG。
   - 转 Base64。
   - 连同识别结果一起上报。
6. 识别失败后提示失败。
7. 后台拉取图片、图片转特征、人脸识别需要并行进行。
8. 新图片拉取并转为特征后，识别页面无需退出或重开，应尽快识别到新人脸。

---

## 2. 总体设计结论

推荐采用 **主进程实时识别 + 独立进程图片导入 + 主进程热更新搜索库** 的结构。

```text
主进程
  ├─ MainActivity
  │   ├─ 清除人脸数据
  │   └─ 打开人脸识别
  │
  ├─ FaceSyncService
  │   ├─ 每 30s 拉取后端人脸图片列表
  │   ├─ 写入本地导入任务表
  │   ├─ 启动独立导入进程
  │   ├─ 应用已提取好的 feature 到 FaceAISDK 搜索库
  │   └─ 补传失败的识别上报记录
  │
  └─ EntryFaceSearchActivity
      ├─ CameraX 持续识别
      ├─ FaceAISDK 1:N 搜索
      ├─ 识别成功提示
      ├─ 从 SDK 回调 Bitmap 生成抓拍图
      ├─ 压缩 JPEG
      ├─ Base64 编码
      └─ 上报后端

独立进程 :face_import
  ├─ 下载后端图片
  ├─ Bitmap 解码与压缩
  ├─ Image2FaceFeature 提取人脸特征
  └─ 写入 pending_face_feature 表
```

核心原则：

```text
识别页面永远优先；
图片下载和图片转 feature 放到独立进程；
主进程只做轻量 feature 写入搜索库；
识别成功后使用当前场景 Bitmap 做抓拍上报。
```

---

## 3. 为什么要使用双进程

不要在识别页所在主进程里同时做这两件事：

```text
CameraX 实时送帧识别
+
后端图片下载后 Image2FaceFeature 提取特征
```

原因：

1. 摄像头识别和图片转特征都可能使用 FaceAISDK 的推理能力。
2. 图片解码、压缩、特征提取都比较重，容易导致识别页面卡顿、掉帧。
3. 展会入口场景的最高优先级是现场识别流畅，而不是后台导入速度。
4. FaceAISDK Demo 中图片批量导入时也存在暂停/恢复搜索的设计思路；你的需求不能暂停识别，因此更适合把图片转特征放到独立进程。

最终取舍：

```text
主进程：只负责摄像头识别、拉接口、轻量热更新、上报。
导入进程：只负责下载图片、解码图片、提取 feature。
```

---

## 4. Android 模块结构建议

```text
com.xxx.expo.face
  ├─ MainActivity.kt
  ├─ EntryFaceSearchActivity.kt
  │
  ├─ sync
  │   ├─ FaceSyncService.kt
  │   ├─ FaceHotUpdateBus.kt
  │   ├─ EntryReportUploader.kt
  │   └─ FaceApi.kt
  │
  ├─ importer
  │   ├─ FaceImportService.kt
  │   ├─ ImageDownloader.kt
  │   └─ BitmapExt.kt
  │
  ├─ db
  │   ├─ AppDb.kt
  │   ├─ RemoteFaceEntity.kt
  │   ├─ FaceImportTaskEntity.kt
  │   ├─ PendingFaceFeatureEntity.kt
  │   └─ EntryReportQueueEntity.kt
  │
  ├─ sdk
  │   ├─ FaceSdkInitializer.kt
  │   ├─ FaceSdkFeatureApplier.kt
  │   └─ FacePaths.kt
  │
  └─ util
      ├─ SnapshotUtils.kt
      ├─ DeviceIdProvider.kt
      └─ NotificationFactory.kt
```

---

## 5. Gradle 依赖

示例：

```gradle
repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.faceaisdk:Android:2026.06.15.froup")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-service:2.8.4")

    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
```

> 版本号可以按项目现有依赖统一调整。

---

## 6. AndroidManifest 配置

```xml
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />

<application>

    <!-- 主进程：同步、识别、热更新、上报 -->
    <service
        android:name=".sync.FaceSyncService"
        android:exported="false"
        android:foregroundServiceType="dataSync" />

    <!-- 独立进程：下载后端图片、图片转 feature -->
    <service
        android:name=".importer.FaceImportService"
        android:exported="false"
        android:process=":face_import"
        android:foregroundServiceType="dataSync" />

</application>
```

说明：

- `FaceSyncService` 在主进程运行。
- `FaceImportService` 在 `:face_import` 独立进程运行。
- 如果只要求 App 前台期间同步，可以不用前台服务；如果 App 退到后台仍要同步，需要前台服务。
- 30 秒轮询不建议使用 WorkManager 周期任务，因为周期任务最小间隔通常不满足 30 秒级别需求。

---

## 7. SDK 初始化

```kotlin
class ExpoFaceApp : Application() {
    override fun onCreate() {
        super.onCreate()

        FacePaths.init(this)
    }
}
```

```kotlin
object FacePaths {
    lateinit var CACHE_SEARCH_FACE_DIR: String
    lateinit var CACHE_FACE_LOG_DIR: String

    fun init(context: Context) {
        CACHE_SEARCH_FACE_DIR = context.filesDir.absolutePath + "/FaceAI/Search/"
        CACHE_FACE_LOG_DIR = context.filesDir.absolutePath + "/FaceAI/Log/"

        File(CACHE_SEARCH_FACE_DIR).mkdirs()
        File(CACHE_FACE_LOG_DIR).mkdirs()
    }
}
```

---

## 8. 本地数据库设计

### 8.1 后端人脸图片信息表

```kotlin
@Entity(tableName = "remote_face")
data class RemoteFaceEntity(
    @PrimaryKey val faceId: String,
    val personId: String,
    val name: String?,
    val imageUrl: String?,
    val imageMd5: String?,
    val version: Long,
    val deleted: Boolean,
    val featureReady: Boolean,
    val updatedAt: Long
)
```

### 8.2 图片导入任务表

```kotlin
@Entity(tableName = "face_import_task")
data class FaceImportTaskEntity(
    @PrimaryKey val faceId: String,
    val personId: String,
    val imageUrl: String,
    val imageMd5: String?,
    val version: Long,
    val status: String,
    // PENDING / RUNNING / DONE / FAILED
    val retryCount: Int,
    val lastError: String?,
    val createdAt: Long,
    val updatedAt: Long
)
```

### 8.3 待应用 feature 表

```kotlin
@Entity(tableName = "pending_face_feature")
data class PendingFaceFeatureEntity(
    @PrimaryKey val faceId: String,
    val personId: String,
    val feature: String,
    val version: Long,
    val createdAt: Long,
    val applied: Boolean
)
```

### 8.4 识别上报队列表

不要把大 Base64 长期存在数据库里，建议保存压缩后的 JPG 文件路径。立即上报时再转 Base64；失败补传时再读取文件转 Base64。

```kotlin
@Entity(tableName = "entry_report_queue")
data class EntryReportQueueEntity(
    @PrimaryKey val traceId: String,
    val eventId: String,
    val deviceId: String,
    val faceId: String,
    val personId: String?,
    val score: Float,
    val livenessValue: Float,
    val recognizedAt: Long,
    val snapshotPath: String?,
    val status: String,
    // PENDING / SUCCESS / FAILED
    val retryCount: Int,
    val lastError: String?
)
```

---

## 9. 首页 MainActivity

首页只做三件事：

1. 启动同步服务。
2. 清除人脸数据。
3. 打开识别页。

```kotlin
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        startService(Intent(this, FaceSyncService::class.java))

        findViewById<Button>(R.id.btn_clear_face_data).setOnClickListener {
            confirmClearFaceData()
        }

        findViewById<Button>(R.id.btn_open_face_search).setOnClickListener {
            startActivity(Intent(this, EntryFaceSearchActivity::class.java))
        }
    }

    private fun confirmClearFaceData() {
        AlertDialog.Builder(this)
            .setTitle("清除人脸数据")
            .setMessage("确定清除本机所有人脸数据吗？展会结束后可执行此操作。")
            .setPositiveButton("确定") { _, _ ->
                lifecycleScope.launch {
                    clearAllFaceDataAfterExpoFinished()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private suspend fun clearAllFaceDataAfterExpoFinished() {
        withContext(Dispatchers.IO) {
            stopService(Intent(this@MainActivity, FaceSyncService::class.java))
            stopService(Intent(this@MainActivity, FaceImportService::class.java))

            FaceSearchEngine
                .Companion
                .getInstance()
                .stopSearchProcess()

            FaceSearchFeatureManger
                .getInstance(applicationContext)
                .clearAllFaceFaceFeature()

            AppDb.get(applicationContext).clearAllTables()

            File(applicationContext.filesDir, "entry_snapshots")
                .deleteRecursively()
        }

        FaceHotUpdateBus.notifyFeatureChanged()

        Toast.makeText(this, "本机人脸数据已清除", Toast.LENGTH_SHORT).show()
    }
}
```

注意：

```text
如果清除后同步服务还在运行，30 秒后数据可能又会被拉回来。
展会结束清理时，应停止同步服务，并清除当前 eventId 或回到展会选择页。
```

---

## 10. 主进程 FaceSyncService

职责：

```text
1. 每 30 秒拉取后端图片列表。
2. 将新增/更新图片写入导入任务表。
3. 启动独立导入进程。
4. 轮询 pending_face_feature。
5. 将 feature 写入 FaceAISDK 搜索库。
6. 通知识别页刷新搜索参数。
7. 补传失败的识别记录。
```

```kotlin
class FaceSyncService : LifecycleService() {

    private val db by lazy { AppDb.get(applicationContext) }
    private val api by lazy { RetrofitHolder.faceApi }

    override fun onCreate() {
        super.onCreate()

        startForeground(
            1001,
            NotificationFactory.createSyncNotification(this)
        )

        lifecycleScope.launch {
            launch {
                pullImageLoop(eventId = CurrentExpo.eventId)
            }

            launch {
                applyPendingFeatureLoop()
            }

            launch {
                uploadPendingEntryLoop()
            }
        }
    }

    private suspend fun pullImageLoop(eventId: String) {
        while (currentCoroutineContext().isActive) {
            runCatching {
                pullOnce(eventId)
            }.onFailure {
                Log.e("FaceSyncService", "pull face images failed", it)
            }

            delay(30_000)
        }
    }

    private suspend fun pullOnce(eventId: String) {
        val cursor = db.syncCursorDao().getCursor(eventId)

        val resp = api.pullFaceImages(
            eventId = eventId,
            cursor = cursor,
            limit = 200
        )

        resp.items.forEach { item ->
            if (item.deleted) {
                deleteLocalFace(item.faceId)
                return@forEach
            }

            val old = db.remoteFaceDao().findByFaceId(item.faceId)

            val needImport =
                old == null ||
                old.version < item.version ||
                old.imageMd5 != item.imageMd5 ||
                !old.featureReady

            db.remoteFaceDao().upsert(
                RemoteFaceEntity(
                    faceId = item.faceId,
                    personId = item.personId,
                    name = item.name,
                    imageUrl = item.imageUrl,
                    imageMd5 = item.imageMd5,
                    version = item.version,
                    deleted = false,
                    featureReady = false,
                    updatedAt = System.currentTimeMillis()
                )
            )

            if (needImport) {
                db.faceImportTaskDao().upsert(
                    FaceImportTaskEntity(
                        faceId = item.faceId,
                        personId = item.personId,
                        imageUrl = item.imageUrl,
                        imageMd5 = item.imageMd5,
                        version = item.version,
                        status = "PENDING",
                        retryCount = 0,
                        lastError = null,
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }

        db.syncCursorDao().saveCursor(eventId, resp.nextCursor)

        startService(
            Intent(this, FaceImportService::class.java)
                .putExtra("eventId", eventId)
        )
    }

    private suspend fun deleteLocalFace(faceId: String) {
        FaceSearchFeatureManger
            .getInstance(applicationContext)
            .deleteFaceFaceFeature(faceId)

        db.remoteFaceDao().markDeleted(faceId)
        db.faceImportTaskDao().deleteByFaceId(faceId)
        db.pendingFaceFeatureDao().deleteByFaceId(faceId)

        FaceHotUpdateBus.notifyFeatureChanged()
    }
}
```

---

## 11. 独立进程 FaceImportService

职责：

```text
1. 从 face_import_task 表取 PENDING 任务。
2. 下载图片。
3. 解码并压缩 Bitmap。
4. 使用 Image2FaceFeature 提取 feature。
5. 写入 pending_face_feature 表。
6. 不直接操作主进程正在使用的搜索库。
```

```kotlin
class FaceImportService : LifecycleService() {

    private val db by lazy { AppDb.get(applicationContext) }
    private val downloader by lazy { ImageDownloader() }

    override fun onCreate() {
        super.onCreate()

        startForeground(
            1002,
            NotificationFactory.createImportNotification(this)
        )

        lifecycleScope.launch(Dispatchers.IO) {
            importLoop()
        }
    }

    private suspend fun importLoop() {
        while (currentCoroutineContext().isActive) {
            val task = db.faceImportTaskDao().nextPendingTask()

            if (task == null) {
                delay(1000)
                continue
            }

            processOne(task)
        }
    }

    private suspend fun processOne(task: FaceImportTaskEntity) {
        db.faceImportTaskDao().markRunning(task.faceId)

        runCatching {
            val bitmap = downloader.downloadBitmap(
                url = task.imageUrl,
                maxWidth = 1080,
                maxHeight = 1080
            )

            val feature = extractFeature(
                bitmap = bitmap,
                faceId = task.faceId
            )

            db.pendingFaceFeatureDao().upsert(
                PendingFaceFeatureEntity(
                    faceId = task.faceId,
                    personId = task.personId,
                    feature = feature,
                    version = task.version,
                    createdAt = System.currentTimeMillis(),
                    applied = false
                )
            )

            db.faceImportTaskDao().markDone(task.faceId)

        }.onFailure { e ->
            db.faceImportTaskDao().markFailed(
                faceId = task.faceId,
                error = e.message ?: "unknown error"
            )
        }
    }

    private suspend fun extractFeature(
        bitmap: Bitmap,
        faceId: String
    ): String = suspendCancellableCoroutine { cont ->

        Image2FaceFeature
            .getInstance(applicationContext)
            .getFaceFeatureByBitmap(
                bitmap,
                faceId,
                object : Image2FaceFeature.Callback {

                    override fun onSuccess(
                        croppedBitmap: Bitmap,
                        faceID: String,
                        faceFeature: String
                    ) {
                        bitmap.recycleSafely()
                        croppedBitmap.recycleSafely()

                        if (cont.isActive) {
                            cont.resume(faceFeature) {}
                        }
                    }

                    override fun onFailed(msg: String) {
                        bitmap.recycleSafely()

                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException(msg)
                            )
                        }
                    }
                }
            )
    }
}
```

---

## 12. 图片下载与压缩

```kotlin
class ImageDownloader {

    suspend fun downloadBitmap(
        url: String,
        maxWidth: Int,
        maxHeight: Int
    ): Bitmap {
        val bytes = OkHttpClientHolder.client
            .newCall(Request.Builder().url(url).build())
            .execute()
            .use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("download failed: ${resp.code}")
                }
                resp.body?.bytes() ?: throw IOException("empty body")
            }

        return decodeSampledBitmap(bytes, maxWidth, maxHeight)
    }

    private fun decodeSampledBitmap(
        bytes: ByteArray,
        reqWidth: Int,
        reqHeight: Int
    ): Bitmap {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)

        options.inSampleSize = calculateInSampleSize(
            options,
            reqWidth,
            reqHeight
        )

        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.RGB_565

        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IOException("decode bitmap failed")
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2

            while (
                halfHeight / inSampleSize >= reqHeight &&
                halfWidth / inSampleSize >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }

        return inSampleSize
    }
}
```

建议：

```text
IMPORT_CONCURRENCY = 1
```

如果设备性能很好，可以提高到 2。不要一开始就开 4 或 8，否则识别页容易卡。

---

## 13. 主进程热更新搜索库

主进程轮询 `pending_face_feature` 表，将已提取好的 feature 写入 FaceAISDK 搜索库。

```kotlin
private val sdkWriteMutex = Mutex()

private suspend fun applyPendingFeatureLoop() {
    while (currentCoroutineContext().isActive) {
        val pendingList = db.pendingFaceFeatureDao()
            .listUnapplied(limit = 5)

        if (pendingList.isEmpty()) {
            delay(300)
            continue
        }

        applyFeaturesToSdk(pendingList)
    }
}

private suspend fun applyFeaturesToSdk(
    pendingList: List<PendingFaceFeatureEntity>
) {
    sdkWriteMutex.withLock {
        val sdkFeatures = pendingList.map {
            FaceSearchFeature(
                it.faceId,
                it.feature,
                System.currentTimeMillis()
            )
        }

        FaceSearchFeatureManger
            .getInstance(applicationContext)
            .insertFeatures(sdkFeatures)

        pendingList.forEach {
            db.pendingFaceFeatureDao().markApplied(it.faceId)
            db.remoteFaceDao().markFeatureReady(it.faceId)
        }
    }

    FaceHotUpdateBus.notifyFeatureChanged()
}
```

推荐参数：

```kotlin
const val PULL_INTERVAL_MS = 30_000L
const val APPLY_PENDING_INTERVAL_MS = 300L
const val APPLY_BATCH_SIZE = 5
const val IMPORT_CONCURRENCY = 1
```

实时性说明：

```text
独立进程每转完 1~5 个 feature
  ↓
主进程 300ms 左右发现
  ↓
insertFeatures 写入 FaceAISDK 搜索库
  ↓
通知识别页刷新搜索参数
  ↓
新人脸参与识别
```

---

## 14. 热更新事件总线

```kotlin
object FaceHotUpdateBus {

    private val _featureChanged = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1
    )

    val featureChanged: SharedFlow<Unit> = _featureChanged

    fun notifyFeatureChanged() {
        _featureChanged.tryEmit(Unit)
    }
}
```

说明：

- `FaceSyncService` 和 `EntryFaceSearchActivity` 都在主进程，因此普通 `object` 事件总线即可。
- `FaceImportService` 在独立进程，不直接发这个 Bus。
- 独立进程通过 Room 写入 `pending_face_feature`，主进程轮询后再发事件。

---

## 15. 识别页 EntryFaceSearchActivity

识别页职责：

```text
1. 初始化 CameraX。
2. 初始化 FaceAISDK 1:N 搜索参数。
3. 持续将相机帧送入 FaceSearchEngine。
4. 收到热更新事件后刷新搜索参数。
5. 识别成功后抓拍、压缩、Base64 上报。
6. 做重复识别防抖。
```

```kotlin
class EntryFaceSearchActivity : AppCompatActivity() {

    private lateinit var cameraXFragment: FaceCameraXFragment

    private val reporting = AtomicBoolean(false)

    private var lastFaceId: String? = null
    private var lastSuccessAt = 0L

    private val searchThreshold = 0.87f
    private val livenessThreshold = 0.85f

    private val eventId = CurrentExpo.eventId

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_entry_face_search)

        initCamera()
        initFaceSearch()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                FaceHotUpdateBus.featureChanged.collect {
                    refreshFaceSearchParams()
                }
            }
        }
    }

    private fun initCamera() {
        val cameraXBuilder = CameraXBuilder.Builder()
            .setCameraLensFacing(CameraSelector.LENS_FACING_FRONT)
            .setLinearZoom(0.01f)
            .setCameraSizeHigh(false)
            .create()

        cameraXFragment = FaceCameraXFragment.newInstance(cameraXBuilder)

        supportFragmentManager
            .beginTransaction()
            .replace(R.id.fragment_camerax, cameraXFragment)
            .commitNowAllowingStateLoss()

        cameraXFragment.setOnAnalyzerListener(
            object : FaceCameraXFragment.onAnalyzeData {

                override fun analyze(imageProxy: ImageProxy) {
                    if (reporting.get()) {
                        imageProxy.close()
                        return
                    }

                    FaceSearchEngine
                        .Companion
                        .getInstance()
                        .runSearchWithImageProxy(imageProxy, 0)
                }

                override fun backImageSize(
                    imageWidth: Int,
                    imageHeight: Int
                ) {
                    findViewById<GraphicOverlay>(R.id.graphicOverlay)
                        .setCameraInfo(
                            imageWidth,
                            imageHeight,
                            true
                        )
                }
            }
        )
    }

    private fun initFaceSearch() {
        val processBuilder = SearchProcessBuilder.Builder(this)
            .setLifecycleOwner(this)
            .setCameraType(FaceAICameraType.SYSTEM_CAMERA)
            .setNeedFaceLiveness(true)
            .setSearchType(SearchProcessBuilder.SearchType.N_SEARCH_1)
            .setThreshold(searchThreshold)
            .setCallBackAllMatch(true)
            .setSearchIntervalTime(1000)
            .setSearchTimeOut(3000)
            .setMirror(true)
            .setProcessCallBack(object : SearchProcessCallBack() {

                override fun onMostSimilar(
                    faceID: String,
                    score: Float,
                    bitmap: Bitmap,
                    livenessValue: Float
                ) {
                    onRecognized(
                        faceId = faceID,
                        score = score,
                        livenessValue = livenessValue,
                        sceneBitmap = bitmap
                    )
                }

                override fun onFaceMatched(
                    matchedResults: MutableList<Any>,
                    searchBitmap: Bitmap,
                    livenessValue: Float
                ) {
                    // 可选：需要候选列表时处理
                }

                override fun onFaceDetected(result: MutableList<Any>) {
                    findViewById<GraphicOverlay>(R.id.graphicOverlay)
                        .drawRect(result)
                }

                override fun onProcessTips(code: Int) {
                    handleSearchTips(code)
                }

                override fun onLog(log: String) {
                    Log.d("FaceSearch", log)
                }
            })
            .create()

        FaceSearchEngine
            .Companion
            .getInstance()
            .initSearchParams(processBuilder)
    }

    private fun refreshFaceSearchParams() {
        runOnUiThread {
            initFaceSearch()
        }
    }

    private fun onRecognized(
        faceId: String,
        score: Float,
        livenessValue: Float,
        sceneBitmap: Bitmap
    ) {
        val now = System.currentTimeMillis()

        if (score < searchThreshold || livenessValue < livenessThreshold) {
            showFail("识别失败")
            return
        }

        if (faceId == lastFaceId && now - lastSuccessAt < 5000) {
            return
        }

        if (!reporting.compareAndSet(false, true)) {
            return
        }

        lastFaceId = faceId
        lastSuccessAt = now

        showSuccess("识别成功")

        val snapshotBitmap = sceneBitmap.safeCopy()

        lifecycleScope.launch {
            reportSuccessWithSnapshot(
                faceId = faceId,
                score = score,
                livenessValue = livenessValue,
                recognizedAt = now,
                snapshotBitmap = snapshotBitmap
            )

            delay(1500)
            reporting.set(false)
            showTips("请下一位入场")
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        FaceSearchEngine
            .Companion
            .getInstance()
            .stopSearchProcess()
    }
}
```

---

## 16. 识别成功抓拍与 Base64 上报

关键点：

```text
直接使用 onMostSimilar(...) 回调中的 Bitmap。
不建议额外调用 CameraX takePicture()，否则会增加延迟和复杂度。
```

```kotlin
private suspend fun reportSuccessWithSnapshot(
    faceId: String,
    score: Float,
    livenessValue: Float,
    recognizedAt: Long,
    snapshotBitmap: Bitmap?
) {
    val db = AppDb.get(applicationContext)
    val deviceId = DeviceIdProvider.get(this)

    val person = db.remoteFaceDao().findByFaceId(faceId)
    val traceId = "${deviceId}_${faceId}_$recognizedAt"

    val snapshotPath = withContext(Dispatchers.Default) {
        snapshotBitmap?.let {
            SnapshotUtils.saveLowQualityJpeg(
                context = applicationContext,
                bitmap = it,
                traceId = traceId,
                maxSide = 480,
                quality = 45
            )
        }
    }

    val queueEntity = EntryReportQueueEntity(
        traceId = traceId,
        eventId = eventId,
        deviceId = deviceId,
        faceId = faceId,
        personId = person?.personId,
        score = score,
        livenessValue = livenessValue,
        recognizedAt = recognizedAt,
        snapshotPath = snapshotPath,
        status = "PENDING",
        retryCount = 0,
        lastError = null
    )

    db.entryReportQueueDao().insertOrIgnore(queueEntity)

    val uploadResult = runCatching {
        EntryReportUploader.uploadOne(
            context = applicationContext,
            api = RetrofitHolder.faceApi,
            entity = queueEntity
        )
    }

    if (uploadResult.isSuccess) {
        db.entryReportQueueDao().markSuccess(traceId)
        snapshotPath?.let { SnapshotUtils.deleteFile(it) }
    } else {
        db.entryReportQueueDao().markFailed(
            traceId = traceId,
            error = uploadResult.exceptionOrNull()?.message ?: "upload failed"
        )
    }

    snapshotBitmap?.recycleSafely()
}
```

---

## 17. 抓拍工具 SnapshotUtils

```kotlin
object SnapshotUtils {

    fun saveLowQualityJpeg(
        context: Context,
        bitmap: Bitmap,
        traceId: String,
        maxSide: Int = 480,
        quality: Int = 45
    ): String {
        val dir = File(context.filesDir, "entry_snapshots")
        if (!dir.exists()) {
            dir.mkdirs()
        }

        val resized = resizeKeepRatio(bitmap, maxSide)
        val file = File(dir, "$traceId.jpg")

        FileOutputStream(file).use { fos ->
            resized.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }

        if (resized !== bitmap) {
            resized.recycleSafely()
        }

        return file.absolutePath
    }

    fun fileToBase64(path: String): String {
        val bytes = File(path).readBytes()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun deleteFile(path: String) {
        runCatching {
            File(path).delete()
        }
    }

    private fun resizeKeepRatio(
        bitmap: Bitmap,
        maxSide: Int
    ): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val currentMaxSide = maxOf(width, height)

        if (currentMaxSide <= maxSide) {
            return bitmap
        }

        val scale = maxSide.toFloat() / currentMaxSide.toFloat()
        val targetWidth = (width * scale).toInt()
        val targetHeight = (height * scale).toInt()

        return Bitmap.createScaledBitmap(
            bitmap,
            targetWidth,
            targetHeight,
            true
        )
    }
}
```

Bitmap 扩展：

```kotlin
fun Bitmap.safeCopy(): Bitmap? {
    return runCatching {
        copy(Bitmap.Config.RGB_565, false)
    }.getOrNull()
}

fun Bitmap.recycleSafely() {
    runCatching {
        if (!isRecycled) {
            recycle()
        }
    }
}
```

建议参数：

```text
maxSide = 480
quality = 45
Base64.NO_WRAP
不加 data:image/jpeg;base64, 前缀
```

如果网络较差，可以调低：

```text
maxSide = 360
quality = 35
```

---

## 18. 识别结果上报工具

这里只保留 Android 端抽象，不展开后端实现。

```kotlin
object EntryReportUploader {

    suspend fun uploadOne(
        context: Context,
        api: FaceApi,
        entity: EntryReportQueueEntity
    ) {
        val snapshotBase64 = entity.snapshotPath
            ?.takeIf { File(it).exists() }
            ?.let { SnapshotUtils.fileToBase64(it) }

        api.reportEntryRecognition(
            eventId = entity.eventId,
            req = EntryRecognitionReq(
                eventId = entity.eventId,
                deviceId = entity.deviceId,
                personId = entity.personId,
                faceId = entity.faceId,
                score = entity.score,
                livenessValue = entity.livenessValue,
                recognizedAt = entity.recognizedAt,
                traceId = entity.traceId,
                snapshotMimeType = if (snapshotBase64 != null) "image/jpeg" else null,
                snapshotBase64 = snapshotBase64
            )
        )
    }
}
```

```kotlin
data class EntryRecognitionReq(
    val eventId: String,
    val deviceId: String,
    val personId: String?,
    val faceId: String,
    val score: Float,
    val livenessValue: Float,
    val recognizedAt: Long,
    val traceId: String,
    val snapshotMimeType: String?,
    val snapshotBase64: String?
)
```

```kotlin
interface FaceApi {

    suspend fun pullFaceImages(
        eventId: String,
        cursor: String?,
        limit: Int
    ): PullFaceImagesResp

    suspend fun reportEntryRecognition(
        eventId: String,
        req: EntryRecognitionReq
    )
}
```

> 真实项目里可用 Retrofit 注解实现，这里只保留 Android 侧调用抽象。

---

## 19. 失败补传

`FaceSyncService` 中持续补传失败识别记录。

```kotlin
private suspend fun uploadPendingEntryLoop() {
    while (currentCoroutineContext().isActive) {
        runCatching {
            uploadPendingEntriesOnce()
        }.onFailure {
            Log.e("FaceSyncService", "upload pending entry failed", it)
        }

        delay(5000)
    }
}

private suspend fun uploadPendingEntriesOnce() {
    val list = db.entryReportQueueDao()
        .listPending(limit = 10)

    list.forEach { entity ->
        val result = runCatching {
            EntryReportUploader.uploadOne(
                context = applicationContext,
                api = RetrofitHolder.faceApi,
                entity = entity
            )
        }

        if (result.isSuccess) {
            db.entryReportQueueDao().markSuccess(entity.traceId)
            entity.snapshotPath?.let {
                SnapshotUtils.deleteFile(it)
            }
        } else {
            db.entryReportQueueDao().increaseRetry(
                traceId = entity.traceId,
                error = result.exceptionOrNull()?.message ?: "upload failed"
            )
        }
    }
}
```

补传策略建议：

```text
每 5 秒扫描一次。
每次最多补传 10 条。
成功后删除本地抓拍文件。
失败后 retryCount + 1。
超过一定次数可以延长重试间隔。
```

---

## 20. 防重复识别

识别成功后同一个人可能连续出现在摄像头中，需要防抖。

```kotlin
if (faceId == lastFaceId && now - lastSuccessAt < 5000) {
    return
}
```

建议：

```text
同一个 faceId 5 秒内不重复上报。
同一个 traceId 数据库 insertOrIgnore。
最终是否允许重复入场由业务接口返回决定。
```

---

## 21. UI 状态建议

识别页建议有以下状态：

```text
1. 请正对摄像头
2. 识别中
3. 识别成功
4. 识别失败
5. 本机暂无人脸数据
6. 请下一位入场
7. 网络异常，记录已缓存
```

成功状态建议显示 1.5 秒：

```kotlin
showSuccess("识别成功")
delay(1500)
reporting.set(false)
showTips("请下一位入场")
```

---

## 22. 清除数据逻辑

清除人脸数据需要清理：

```text
1. FaceAISDK 搜索特征库
2. remote_face 表
3. face_import_task 表
4. pending_face_feature 表
5. sync cursor
6. entry_report_queue 表，可按业务决定是否清
7. entry_snapshots 文件夹
```

展会结束清理建议流程：

```text
停止 FaceSyncService
停止 FaceImportService
停止 FaceSearchEngine
清除 FaceAISDK 搜索库
清除 Room 数据
清除抓拍缓存
清除当前 eventId
回到展会选择页或首页
```

---

## 23. 异常与边界处理

### 23.1 图片导入失败

常见原因：

```text
图片下载失败
图片无法解码
图片没有人脸
图片多人脸
人脸太小
图片太模糊
侧脸角度太大
SDK 提取特征失败
```

处理建议：

```text
retryCount + 1
最多重试 3 次
失败原因保存到 face_import_task.lastError
必要时显示到本机调试页
```

### 23.2 本地无人脸库

识别页收到 SDK 的空库提示时：

```text
提示：本机暂无人脸数据，正在同步中
继续保持识别页运行
后台同步完成后自动热更新
```

### 23.3 网络失败

```text
拉图失败：等待下一轮 30s 重试
上报失败：写入 entry_report_queue，后台补传
图片下载失败：导入任务重试
```

### 23.4 内存控制

```text
后端图片导入时 maxWidth/maxHeight 建议 1080
抓拍上报 maxSide 建议 480 或 360
Bitmap.Config 使用 RGB_565
使用后及时 recycle
导入并发默认 1
```

---

## 24. 完整运行时序

```text
App 启动
  ↓
MainActivity 启动 FaceSyncService
  ↓
FaceSyncService 每 30s 拉取后端图片列表
  ↓
新增/更新图片写入 face_import_task
  ↓
启动 :face_import 进程
  ↓
FaceImportService 下载图片
  ↓
Image2FaceFeature 提取 feature
  ↓
pending_face_feature 写入成功
  ↓
主进程 applyPendingFeatureLoop 发现新 feature
  ↓
FaceSearchFeatureManger.insertFeatures
  ↓
FaceHotUpdateBus.notifyFeatureChanged
  ↓
EntryFaceSearchActivity refreshFaceSearchParams
  ↓
新人脸参与实时识别
```

识别成功时序：

```text
摄像头送帧
  ↓
FaceSearchEngine 1:N 搜索
  ↓
onMostSimilar 回调
  ↓
判断 score 与 livenessValue
  ↓
识别成功
  ↓
复制 sceneBitmap
  ↓
压缩为低质量 JPEG
  ↓
保存本地 snapshotPath
  ↓
读取文件转 Base64.NO_WRAP
  ↓
上报识别记录
  ↓
成功：删除本地抓拍图
  ↓
失败：保留队列和文件，等待补传
```

---

## 25. 推荐最终参数

```kotlin
const val PULL_INTERVAL_MS = 30_000L
const val IMPORT_CONCURRENCY = 1
const val APPLY_BATCH_SIZE = 5
const val APPLY_INTERVAL_MS = 300L

const val SEARCH_THRESHOLD = 0.87f
const val LIVENESS_THRESHOLD = 0.85f
const val SEARCH_INTERVAL_MS = 1000L
const val SEARCH_TIMEOUT_MS = 3000L

const val SNAPSHOT_MAX_SIDE = 480
const val SNAPSHOT_JPEG_QUALITY = 45
const val SAME_FACE_DEBOUNCE_MS = 5000L
```

如果低端设备卡顿：

```text
SNAPSHOT_MAX_SIDE 改为 360
SNAPSHOT_JPEG_QUALITY 改为 35
APPLY_BATCH_SIZE 改为 1~3
SEARCH_INTERVAL_MS 改为 1500
```

---

## 26. 最终结论

Android 端最终采用：

```text
主进程：实时识别 + 轮询拉图 + 热更新搜索库 + 识别结果上报
独立进程：下载图片 + 图片转 feature
Room：作为主进程和导入进程之间的数据中转
FaceAISDK：负责本地 1:N 搜索和图片提取 feature
Base64 抓拍：识别成功后使用 SDK 回调 Bitmap，压缩为低质量 JPG 后上报
```

这套方案可以满足：

```text
进入 App 后持续拉后端图片；
打开识别页后识别不中断；
后端新图片拉取后可实时进入识别库；
识别成功后有低质量抓拍图 Base64 上报；
网络失败时可本地缓存并补传；
展会结束可一键清理本机数据。
```
