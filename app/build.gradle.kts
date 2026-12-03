// Imported here because inside an Android build script "java." means the Java settings block, not the package.
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.Executors

plugins {
    id("com.android.application")
    id("com.chaquo.python")
}

fun spoonerRepoForApp() = (findProperty("spooner.repo") as String?) ?: "citizenspooner/SpoonerSystems-Beta"
fun spoonerVersionForApp() = (findProperty("spooner.version") as String?) ?: "main"

// The app's version, shown in Android's app info and used in the APK file name.
val appVersion = "1.0"

// APK file name: Spooner-Sys-Port-G-<version>-debug.apk (or -release.apk)
base {
    archivesName.set("Spooner-Sys-Port-G-$appVersion")
}

android {
    namespace = "com.grrminator.spoonersystems"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.grrminator.spoonersystems"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = appVersion
        // The app downloads each ship model from his repo, at the same version, the first time it is shown.
        buildConfigField("String", "SPOONER_MODELS_URL",
            "\"https://raw.githubusercontent.com/${spoonerRepoForApp()}/${spoonerVersionForApp()}/models/holo/\"")
        ndk {
            // 64-bit phones/tablets, and the x86_64 emulator
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // His .glb models and .pyc must be stored as-is.
    androidResources {
        noCompress += listOf("glb", "pyc", "bin", "json")
    }
}

chaquopy {
    defaultConfig {
        // MUST match the Python that built server/dash_server.pyc (his runtime/python is 3.13).
        version = "3.13"
        pip {
            // grpcio has no Android builds: the app ships a small pure-Python `grpc` (src/main/python/grpc) on h2.
            install("h2==4.2.0")
            install("protobuf==6.31.1")   // pure-Python wheel
        }
    }
}

// CitizenSpooner's program is NOT in this repo. Each build downloads the parts the app needs (his dashboard,
// service and keybind data) from his GitHub, at the version set by spooner.version in gradle.properties, and
// packs them into the APK unchanged. Downloads are kept in .spooner/<version>/ so each version is fetched once.
abstract class FetchSpooner : DefaultTask() {
    @get:Input abstract val repo: Property<String>
    @get:Input abstract val ref: Property<String>
    @get:Input abstract val includeModels: Property<Boolean>
    @get:OutputDirectory abstract val dest: DirectoryProperty

    @TaskAction
    fun fetch() {
        val dir = dest.get().asFile
        val done = File(dir, ".complete")
        if (done.isFile && done.readText() == includeModels.get().toString()) return
        val http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20)).build()
        fun get(url: String): HttpResponse<ByteArray> {
            val b = HttpRequest.newBuilder(URI(url)).header("User-Agent", "Android-Port-Spooner-Systems-build")
            System.getenv("GITHUB_TOKEN")?.takeIf { it.isNotBlank() }?.let { b.header("Authorization", "Bearer $it") }
            return http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray())
        }

        // 1. The list of files at that version.
        val treeUrl = "https://api.github.com/repos/${repo.get()}/git/trees/${ref.get()}?recursive=1"
        val tree = get(treeUrl)
        if (tree.statusCode() != 200)
            throw GradleException("Couldn't list Spooner ${ref.get()} on GitHub (HTTP ${tree.statusCode()}). Check spooner.version in gradle.properties and your internet connection.")
        val blobs = Regex("\\{[^{}]*\\}").findAll(String(tree.body(), Charsets.UTF_8)).mapNotNull { m ->
            val o = m.value
            if (!Regex("\"type\"\\s*:\\s*\"blob\"").containsMatchIn(o)) null
            else Pair(Regex("\"path\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(o)!!.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\"),
                      Regex("\"size\"\\s*:\\s*(\\d+)").find(o)?.groupValues?.get(1)?.toLong() ?: -1L)
        }.toList()
        val top = setOf("data/window.json", "VERSION", "LICENSE", "README.md", "THIRD-PARTY.txt")
        val wanted = blobs.filter { (p, _) ->
            p in top || p.startsWith("app/") || p.startsWith("server/") || p.startsWith("keybinds/") ||
                (includeModels.get() && p.startsWith("models/"))
        }
        if (wanted.none { it.first == "server/dash_server.pyc" })
            throw GradleException("Spooner ${ref.get()} has no server/dash_server.pyc - this version can't be used.")

        // 2. Download them (8 at a time), checking each file's size.
        dir.deleteRecursively(); dir.mkdirs()
        val pool = Executors.newFixedThreadPool(8)
        try {
            wanted.map { (path, size) ->
                pool.submit<Unit> {
                    val enc = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                    val r = get("https://raw.githubusercontent.com/${repo.get()}/${ref.get()}/$enc")
                    if (r.statusCode() != 200 || (size >= 0 && r.body().size.toLong() != size))
                        throw GradleException("Download of $path failed (HTTP ${r.statusCode()}, ${r.body().size} of $size bytes)")
                    val f = File(dir, path); f.parentFile.mkdirs(); f.writeBytes(r.body())
                }
            }.forEach { it.get() }
        } finally { pool.shutdown() }

        // 3. Ship names, for the app's on-demand model downloads.
        val names = blobs.map { it.first }.filter { it.startsWith("models/holo/") && it.endsWith(".glb") && it.count { c -> c == '/' } == 2 }
            .map { it.removePrefix("models/holo/").removeSuffix(".glb") }.sorted()
        File(dir, "models-index.txt").writeText(names.joinToString("\n"))
        done.writeText(includeModels.get().toString())
        logger.lifecycle("Spooner ${ref.get()}: downloaded ${wanted.size} files")
    }
}

val spoonerRepo = (findProperty("spooner.repo") as String?) ?: "citizenspooner/SpoonerSystems-Beta"
val spoonerVersion = (findProperty("spooner.version") as String?) ?: error("Set spooner.version in gradle.properties")
val wantModels = (findProperty("spooner.includeModels") as String?).toBoolean()

val fetchSpooner = tasks.register<FetchSpooner>("fetchSpooner") {
    repo.set(spoonerRepo)
    ref.set(spoonerVersion)
    includeModels.set(wantModels)
    dest.set(rootProject.layout.projectDirectory.dir(".spooner/$spoonerVersion"))
}
val copySpooner = tasks.register<Sync>("copySpoonerFiles") {
    from(fetchSpooner) { exclude(".complete") }
    into(layout.projectDirectory.dir("src/main/assets/spooner"))
}
tasks.named("preBuild") { dependsOn(copySpooner) }
