import com.android.build.api.artifact.SingleArtifact
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.util.Base64
import java.util.Properties
import java.util.zip.ZipFile

// The app: screens in Compose, Material 3 as Android has it, on the kit.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The upload key a release is signed with, for Google Play, which signs what it hands out with its own: named in
// keystore.properties beside this project (see the README), never in the project itself. Without it, a release is
// signed with the debug key, to be tried on a phone; Google Play refuses one signed so.
val upload = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

// What sends a release to Google Play: a service account's key, playKey in keystore.properties or, by default,
// play-service-account.json beside the upload key.
val playKey = upload?.getProperty("playKey")
    ?: upload?.getProperty("storeFile")?.let { rootProject.file(it).resolveSibling("play-service-account.json").path }

// What puts one on GitHub, for Obtainium: an access token for that repository alone, github-token beside the upload key.
val gitHubToken = upload?.getProperty("storeFile")?.let { rootProject.file(it).resolveSibling("github-token").path }

android {
    namespace = "social.parfait.android"
    // Android 17, its second release: what Compose's own libraries are built against now.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "social.parfait.android"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        // parfait's push server, or one running on the Mac, to try it (see the README).
        buildConfigField("String", "PUSH_SERVER", "\"${providers.gradleProperty("pushServer").getOrElse("https://push.parfait.social")}\"")
    }

    signingConfigs {
        if (upload != null) {
            create("upload") {
                storeFile = rootProject.file(upload.getProperty("storeFile"))
                storePassword = upload.getProperty("storePassword")
                keyAlias = upload.getProperty("keyAlias")
                keyPassword = upload.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// A release's version code: the minutes since 2026 began, read as it's built, so each is above the last, as Google
// Play wants, without raising it by hand. A debug build keeps the one above.
abstract class MinutesSince2026 : ValueSource<Int, ValueSourceParameters.None> {
    override fun obtain(): Int = (System.currentTimeMillis() / 60_000 - 29_453_760).toInt()
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val code = providers.of(MinutesSince2026::class) {}
        val version = android.defaultConfig.versionName
        val name = code.map { "$version.$it" }
        variant.outputs.forEach {
            it.versionCode.set(code)
            // Each its own, as Obtainium tells one from another by it.
            it.versionName.set(name)
        }
        val dryRun = providers.gradleProperty("dry").map { true }.orElse(false)
        val play = tasks.register<SendToPlay>("sendToPlay") {
            group = "publishing"
            description = "Tests the kit, builds a release and sends it to Google Play's closed test."
            dependsOn(":kit:test")
            bundle.set(variant.artifacts.get(SingleArtifact.BUNDLE))
            app.set(variant.applicationId)
            key.set(playKey ?: "")
            dry.set(dryRun)
        }
        val gitHub = tasks.register<PutOnGitHub>("putOnGitHub") {
            group = "publishing"
            description = "Puts what Google Play's closed test has on GitHub, as Google signed it."
            mustRunAfter(play)
            app.set(variant.applicationId)
            key.set(playKey ?: "")
            token.set(gitHubToken ?: "")
            commit.set(providers.exec { commandLine("git", "rev-parse", "HEAD") }.standardOutput.asText.map { it.trim() })
            into.set(layout.buildDirectory.dir("outputs/play"))
            dry.set(dryRun)
        }
        tasks.register("deploy") {
            group = "publishing"
            description = "Sends a release to Google Play's closed test, then puts it on GitHub."
            dependsOn(play, gitHub)
        }
    }
}

/** Something asked of Google Play through its own API, with nothing but what Java has. */
abstract class PlayTask : DefaultTask() {
    @get:Input abstract val app: Property<String>
    @get:Input abstract val key: Property<String>
    @get:Input abstract val dry: Property<Boolean>

    protected companion object {
        val http: HttpClient by lazy {
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build()
        }
    }

    @get:Internal protected val api: String get() = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${app.get()}"

    /** An access token for Play's API, signed for with the service account's own key (OAuth's JWT grant). */
    protected fun playToken(): String {
        val file = File(key.get()).takeIf { it.isFile } ?: throw GradleException("No key for Google Play at \"${key.get()}\": see the README.")
        val account = JsonSlurper().parse(file) as Map<*, *>
        val base64 = Base64.getUrlEncoder().withoutPadding()
        val now = System.currentTimeMillis() / 1000
        val claims = mapOf(
            "iss" to account["client_email"], "scope" to "https://www.googleapis.com/auth/androidpublisher",
            "aud" to "https://oauth2.googleapis.com/token", "iat" to now, "exp" to now + 3600,
        )
        val body = listOf("""{"alg":"RS256","typ":"JWT"}""", JsonOutput.toJson(claims))
            .joinToString(".") { base64.encodeToString(it.toByteArray()) }
        val pem = (account["private_key"] as String).replace(Regex("-----[A-Z ]+-----|\\s"), "")
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)))
        val signature = Signature.getInstance("SHA256withRSA").run { initSign(key); update(body.toByteArray()); sign() }
        val form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", Charsets.UTF_8) +
            "&assertion=$body.${base64.encodeToString(signature)}"
        val request = HttpRequest.newBuilder(URI("https://oauth2.googleapis.com/token"))
            .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form)).build()
        return answer("Google Play", http.send(request, HttpResponse.BodyHandlers.ofString()))["access_token"] as String
    }

    protected fun play(token: String, method: String, url: String, json: String? = null): Map<*, *> = call("Google Play", token, method, url, json)

    protected fun call(who: String, token: String, method: String, url: String, json: String? = null): Map<*, *> {
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofMinutes(1)).header("Authorization", "Bearer $token")
            .apply { if (json != null) header("Content-Type", "application/json") }
            .method(method, json?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody()).build()
        return answer(who, http.send(request, HttpResponse.BodyHandlers.ofString()))
    }

    /** What it answered, or what it said went wrong. */
    protected fun answer(who: String, response: HttpResponse<String>): Map<*, *> {
        val body = response.body().takeIf { it.isNotBlank() }?.let { runCatching { JsonSlurper().parseText(it) as? Map<*, *> }.getOrNull() }
        if (response.statusCode() !in 200..299) {
            val error = body?.get("error")
            val message = (error as? Map<*, *>)?.get("message") ?: body?.get("error_description") ?: body?.get("message") ?: error ?: response.body()
            throw Refused(response.statusCode(), "$who said no (${response.statusCode()}): $message")
        }
        return body ?: emptyMap<String, Any>()
    }

    /** What the closed test has now, the newest first. */
    protected fun inTest(token: String, edit: String): List<Map<*, *>> =
        (play(token, "GET", "$api/edits/$edit/tracks/alpha")["releases"] as? List<*>).orEmpty().map { it as Map<*, *> }
            .sortedByDescending { newest(it) }

    protected fun newest(release: Map<*, *>): Int = (release["versionCodes"] as? List<*>).orEmpty().maxOfOrNull { it.toString().toInt() } ?: 0
}

class Refused(val status: Int, message: String) : GradleException(message)

/**
 * A release sent to Google Play's closed test, as a service account Play lets release to testing tracks only. With
 * -Pdry, it only checks it can, and sends nothing.
 */
abstract class SendToPlay : PlayTask() {
    @get:InputFile abstract val bundle: RegularFileProperty

    @TaskAction
    fun send() {
        val token = playToken()
        val edit = play(token, "POST", "$api/edits", "{}")["id"] as String
        var sent = false
        try {
            if (dry.get()) {
                val now = inTest(token, edit).joinToString { "${it["versionCodes"]} ${it["status"]}" }
                logger.lifecycle("Google Play's closed test has ${now.ifEmpty { "nothing" }}. Nothing sent.")
                return
            }
            val upload = api.replace(".com/", ".com/upload/") + "/edits/$edit/bundles?uploadType=media"
            val request = HttpRequest.newBuilder(URI(upload)).timeout(Duration.ofMinutes(10))
                .header("Authorization", "Bearer $token").header("Content-Type", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofFile(bundle.get().asFile.toPath())).build()
            val code = answer("Google Play", http.send(request, HttpResponse.BodyHandlers.ofString()))["versionCode"].toString()
            val release = mapOf("versionCodes" to listOf(code), "status" to "completed")
            play(token, "PUT", "$api/edits/$edit/tracks/alpha", JsonOutput.toJson(mapOf("track" to "alpha", "releases" to listOf(release))))
            play(token, "POST", "$api/edits/$edit:commit")
            sent = true
            logger.lifecycle("Sent $code to Google Play's closed test.")
        } finally {
            if (!sent) runCatching { play(token, "DELETE", "$api/edits/$edit") }
        }
    }
}

/**
 * What Google Play's closed test has, put on GitHub for those without Play: Obtainium finds it there. It's the APK Google
 * makes and signs, so a phone can go from one to the other. By itself, it catches GitHub up with Play; nothing's done where
 * it has it already. With -Pdry, the APK's only fetched, and nothing's put anywhere.
 */
abstract class PutOnGitHub : PlayTask() {
    /** The file the access token's in. */
    @get:Input abstract val token: Property<String>

    /** What it was built from, for the release's tag: on GitHub already. */
    @get:Input abstract val commit: Property<String>
    @get:OutputDirectory abstract val into: DirectoryProperty

    init {
        // Whether it's there is for GitHub to say.
        outputs.upToDateWhen { false }
    }

    private val repo = "https://api.github.com/repos/notjuliet/parfait-android"

    /** Read each time, and never held: Gradle keeps what a task holds, from one build to the next. */
    private fun secret(): String =
        File(token.get()).takeIf { it.isFile }?.readText()?.trim() ?: throw GradleException("No token for GitHub at \"${token.get()}\": see the README.")

    private fun gitHub(method: String, url: String, json: String? = null) = call("GitHub", secret(), method, url, json)

    @TaskAction
    fun put() {
        val google = playToken()
        val edit = play(google, "POST", "$api/edits", "{}")["id"] as String
        val release = try {
            inTest(google, edit).firstOrNull() ?: throw GradleException("Google Play's closed test has nothing to put on GitHub.")
        } finally {
            runCatching { play(google, "DELETE", "$api/edits/$edit") }
        }
        // Named by Play after the app's own version name.
        val name = Regex("""\d+(\.\d+)+""").find(release["name"].toString())?.value
            ?: throw GradleException("Google Play calls its release \"${release["name"]}\": no version in that.")
        val last = try {
            gitHub("GET", "$repo/releases/latest")["tag_name"] as String
        } catch (none: Refused) {
            if (none.status != 404) throw none
            null
        }
        if (last == name) return logger.lifecycle("GitHub has $name already.")
        val apk = fetch(google, newest(release), into.get().asFile.toPath().resolve("parfait-$name.apk"))
        if (isLocked(apk)) {
            throw GradleException(
                "Google's APK of $name only opens where Play installed it: turn off automatic protection in Play Console " +
                    "(App integrity), then send another. Not put on GitHub.",
            )
        }
        if (dry.get()) return logger.lifecycle("$apk is what would go on GitHub, after ${last ?: "nothing"}. Nothing put there.")

        // Not seen by anyone till the APK's with it.
        val draft = gitHub(
            "POST", "$repo/releases",
            JsonOutput.toJson(mapOf("tag_name" to name, "target_commitish" to commit.get(), "name" to name, "body" to changes(last), "draft" to true)),
        )
        val here = "$repo/releases/${draft["id"]}"
        try {
            val upload = here.replace("//api.", "//uploads.") + "/assets?name=${apk.fileName}"
            val request = HttpRequest.newBuilder(URI(upload)).timeout(Duration.ofMinutes(10))
                .header("Authorization", "Bearer ${secret()}").header("Content-Type", "application/vnd.android.package-archive")
                .POST(HttpRequest.BodyPublishers.ofFile(apk)).build()
            answer("GitHub", http.send(request, HttpResponse.BodyHandlers.ofString()))
            // A PATCH, which Java's own client sends as it's told.
            gitHub("PATCH", here, JsonOutput.toJson(mapOf("draft" to false, "make_latest" to "true")))
        } catch (failure: Exception) {
            runCatching { gitHub("DELETE", here) }
            throw failure
        }
        logger.lifecycle("Put $name on GitHub.")
    }

    /** What's changed since the last, a line each, as the commits say it. */
    private fun changes(last: String?): String {
        if (last == null) return ""
        val commits = gitHub("GET", "$repo/compare/$last...${commit.get()}")["commits"] as? List<*>
        return commits.orEmpty().map { (((it as Map<*, *>)["commit"] as Map<*, *>)["message"] as String).lineSequence().first() }
            .reversed().joinToString("\n") { "- $it" }
    }

    /** Whether Google's put its own check in it (Play's automatic protection), which won't let it open from anywhere else. */
    private fun isLocked(apk: Path): Boolean = ZipFile(apk.toFile()).use { zip ->
        val manifest = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).readBytes()
        // As it's written in one, in either of the two ways.
        listOf(Charsets.UTF_8, Charsets.UTF_16LE).any { "com.pairip" in String(manifest, it) }
    }

    /** The APK for any phone that Google made of a bundle: there a little after the bundle is. */
    private fun fetch(google: String, code: Int, to: Path): Path {
        val id = (1..30).firstNotNullOfOrNull { again ->
            if (again > 1) Thread.sleep(10_000)
            val made = try {
                play(google, "GET", "$api/generatedApks/$code")["generatedApks"] as? List<*>
            } catch (notYet: Refused) {
                if (notYet.status != 404) throw notYet
                null
            }
            made.orEmpty().firstNotNullOfOrNull { ((it as Map<*, *>)["generatedUniversalApk"] as? Map<*, *>)?.get("downloadId") as? String }
        } ?: throw GradleException("Google Play hasn't made an APK of $code yet: ./gradlew putOnGitHub, once it has.")
        val request = HttpRequest.newBuilder(URI("$api/generatedApks/$code/downloads/$id:download?alt=media")).timeout(Duration.ofMinutes(5))
            .header("Authorization", "Bearer $google").build()
        val answered = http.send(request, HttpResponse.BodyHandlers.ofFile(to))
        if (answered.statusCode() != 200) throw GradleException("Google Play said no (${answered.statusCode()}) to its APK of $code.")
        return to
    }
}

dependencies {
    implementation(project(":kit"))
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.browser)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    // Videos and GIFs: Bluesky's videos are HLS streams; full screen has the player's own controls.
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui.compose)
    // Notifications pushed by parfait's server: through Google's push service where the phone has it, or whichever
    // other the person has chosen (UnifiedPush). Neither has any of Google's own code.
    implementation(libs.unifiedpush)
    implementation(libs.unifiedpush.fcm)
}
