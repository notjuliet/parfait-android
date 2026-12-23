import com.android.build.api.artifact.SingleArtifact
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.util.Base64
import java.util.Properties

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

android {
    namespace = "social.parfait.android"
    // Android 17, its second release: what Compose's own libraries are built against now.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "social.parfait.android"
        minSdk = 31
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
        variant.outputs.forEach { it.versionCode.set(code) }
        tasks.register<Deploy>("deploy") {
            group = "publishing"
            description = "Tests the kit, builds a release and sends it to Google Play's internal test."
            dependsOn(":kit:test")
            bundle.set(variant.artifacts.get(SingleArtifact.BUNDLE))
            app.set(variant.applicationId)
            key.set(playKey ?: "")
            dry.set(providers.gradleProperty("dry").map { true }.orElse(false))
        }
    }
}

/**
 * A release sent to Google Play's internal test through Play's own API, with nothing but what Java has: as a service
 * account Play lets release to testing tracks only. With -Pdry, it only checks it can, and sends nothing.
 */
abstract class Deploy : DefaultTask() {
    @get:InputFile abstract val bundle: RegularFileProperty
    @get:Input abstract val app: Property<String>
    @get:Input abstract val key: Property<String>
    @get:Input abstract val dry: Property<Boolean>

    @TaskAction
    fun send() {
        val account = File(key.get()).takeIf { it.isFile }
            ?: throw GradleException("No key for Google Play at \"${key.get()}\": see the README.")
        val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build()
        val token = token(http, JsonSlurper().parse(account) as Map<*, *>)
        val edits = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${app.get()}/edits"
        val edit = call(http, token, "POST", edits, "{}")["id"] as String
        var sent = false
        try {
            if (dry.get()) {
                val releases = call(http, token, "GET", "$edits/$edit/tracks/internal")["releases"] as? List<*>
                val now = releases.orEmpty().joinToString { (it as Map<*, *>).let { r -> "${r["versionCodes"]} ${r["status"]}" } }
                logger.lifecycle("Google Play's internal test has ${now.ifEmpty { "nothing" }}. Nothing sent.")
                return
            }
            val upload = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${app.get()}" +
                "/edits/$edit/bundles?uploadType=media"
            val request = HttpRequest.newBuilder(URI(upload)).timeout(Duration.ofMinutes(10))
                .header("Authorization", "Bearer $token").header("Content-Type", "application/octet-stream")
                .POST(HttpRequest.BodyPublishers.ofFile(bundle.get().asFile.toPath())).build()
            val code = answer(http.send(request, HttpResponse.BodyHandlers.ofString()))["versionCode"].toString()
            val release = mapOf("versionCodes" to listOf(code), "status" to "completed")
            call(http, token, "PUT", "$edits/$edit/tracks/internal", JsonOutput.toJson(mapOf("track" to "internal", "releases" to listOf(release))))
            call(http, token, "POST", "$edits/$edit:commit")
            sent = true
            logger.lifecycle("Sent $code to Google Play's internal test.")
        } finally {
            if (!sent) runCatching { call(http, token, "DELETE", "$edits/$edit") }
        }
    }

    /** An access token for Play's API, signed for with the service account's own key (OAuth's JWT grant). */
    private fun token(http: HttpClient, account: Map<*, *>): String {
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
        return answer(http.send(request, HttpResponse.BodyHandlers.ofString()))["access_token"] as String
    }

    private fun call(http: HttpClient, token: String, method: String, url: String, json: String? = null): Map<*, *> {
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofMinutes(1)).header("Authorization", "Bearer $token")
            .apply { if (json != null) header("Content-Type", "application/json") }
            .method(method, json?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody()).build()
        return answer(http.send(request, HttpResponse.BodyHandlers.ofString()))
    }

    /** What Google answered, or what it said went wrong. */
    private fun answer(response: HttpResponse<String>): Map<*, *> {
        val body = response.body().takeIf { it.isNotBlank() }?.let { runCatching { JsonSlurper().parseText(it) as? Map<*, *> }.getOrNull() }
        if (response.statusCode() !in 200..299) {
            val error = body?.get("error")
            val message = (error as? Map<*, *>)?.get("message") ?: body?.get("error_description") ?: error ?: response.body()
            throw GradleException("Google Play said no (${response.statusCode()}): $message")
        }
        return body ?: emptyMap<String, Any>()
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
