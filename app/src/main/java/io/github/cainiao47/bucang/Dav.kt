package io.github.cainiao47.bucang

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal val backupName = Regex("bucang-(?:auto-[0-9a-f]{8}-)?[0-9]{8}-[0-9]{6}-[0-9a-f]{8}\\.zip")

internal fun webDavBackupChild(root: HttpUrl, href: String): String? {
    val child = root.resolve(href.trim()) ?: return null
    if (child.scheme != root.scheme || child.host != root.host || child.port != root.port ||
        child.username.isNotEmpty() || child.password.isNotEmpty() || child.query != null || child.fragment != null ||
        child.pathSegments.dropLast(1) != root.pathSegments.dropLast(1)) return null
    return child.pathSegments.last().takeIf(backupName::matches)
}

internal data class DavSettings(val address: String, val user: String, val password: String, val folder: String) {
    fun root(): HttpUrl {
        val url = address.trim().toHttpUrl()
        require(url.scheme == "https" && url.query == null && url.fragment == null &&
            url.username.isEmpty() && url.password.isEmpty()) { "请输入不带账户或查询参数的 HTTPS 地址" }
        val builder = url.newBuilder()
        if (url.pathSegments.last().isEmpty()) builder.removePathSegment(url.pathSegments.lastIndex)
        for (segment in folder.trim('/').split('/').filter(String::isNotEmpty)) {
            require(segment != "." && segment != "..")
            builder.addPathSegment(segment)
        }
        return builder.addPathSegment("").build()
    }
}

internal class DavClient(context: Context) {
    private val settings = context.getSharedPreferences("dav", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(3, TimeUnit.MINUTES).build()
    private val keyName = "bucang-webdav"
    private val zipType = "application/zip".toMediaType()

    fun load(): DavSettings = DavSettings(settings.getString("address", "").orEmpty(),
        settings.getString("user", "").orEmpty(), decode(settings.getString("protected", null)),
        settings.getString("folder", "").orEmpty())

    fun save(config: DavSettings) {
        config.root()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val value = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipher.doFinal(config.password.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(settings.edit().putString("address", config.address).putString("user", config.user)
            .putString("folder", config.folder).putString("protected", value).commit())
    }

    private fun decode(value: String?): String {
        if (value == null) return ""
        return runCatching {
            val (iv, encrypted) = value.split(':', limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)).toString(Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(keyName, null) as? SecretKey
        return existing ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(keyName, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun entry(config: DavSettings, name: String): HttpUrl {
        val root = config.root()
        return root.newBuilder().removePathSegment(root.pathSegments.lastIndex).addPathSegment(name).build()
    }

    private fun request(config: DavSettings, url: HttpUrl): Request.Builder =
        Request.Builder().url(url).apply {
            if (config.user.isNotEmpty()) header("Authorization", Credentials.basic(config.user, config.password, Charsets.UTF_8))
        }

    private fun Response.checkStatus() { check(isSuccessful) { "WebDAV 返回 HTTP $code" } }

    suspend fun list(config: DavSettings): List<String> = withContext(Dispatchers.IO) {
        val body = """<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
        val root = config.root()
        val req = request(config, root).header("Depth", "1")
            .method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType())).build()
        client.newCall(req).execute().use { result ->
            result.checkStatus()
            val data = java.io.ByteArrayOutputStream()
            requireNotNull(result.body).byteStream().use { it.copyLimited(data, 4L * 1024 * 1024) }
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(data.toByteArray().inputStream(), null)
            val names = mutableSetOf<String>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "href" && parser.namespace == "DAV:") {
                    webDavBackupChild(root, parser.nextText())?.let(names::add)
                }
            }
            names.sortedDescending()
        }
    }

    suspend fun upload(config: DavSettings, name: String, file: File) = withContext(Dispatchers.IO) {
        require(backupName.matches(name))
        val temporary = entry(config, "$name.partial")
        val target = entry(config, name)
        val contents = file.asRequestBody(zipType)
        try {
            client.newCall(request(config, temporary).put(contents).build()).execute().use { it.checkStatus() }
            val move = request(config, temporary).header("Destination", target.toString()).header("Overwrite", "F")
                .method("MOVE", null).build()
            client.newCall(move).execute().use { result ->
                if (result.code == 405 || result.code == 501) {
                    client.newCall(request(config, target).header("If-None-Match", "*").put(contents).build())
                        .execute().use { it.checkStatus() }
                } else result.checkStatus()
            }
        } finally {
            runCatching { client.newCall(request(config, temporary).delete().build()).execute().close() }
        }
    }

    suspend fun download(config: DavSettings, name: String, target: File) = withContext(Dispatchers.IO) {
        require(backupName.matches(name))
        client.newCall(request(config, entry(config, name)).get().build()).execute().use { result ->
            result.checkStatus()
            target.outputStream().use { out ->
                requireNotNull(result.body).byteStream().use { it.copyLimited(out, 520L * 1024 * 1024) }
            }
        }
    }

    suspend fun deleteAutomatic(config: DavSettings, name: String, owned: Regex) = withContext(Dispatchers.IO) {
        require(backupName.matches(name) && owned.matches(name))
        client.newCall(request(config, entry(config, name)).delete().build()).execute().use {
            if (it.code != 404) it.checkStatus()
        }
    }
}
