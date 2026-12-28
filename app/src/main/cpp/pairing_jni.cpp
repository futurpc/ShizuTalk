#include <jni.h>

#include <sys/socket.h>
#include <sys/time.h>

#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <memory>
#include <vector>

#include <openssl/aead.h>
#include <openssl/bytestring.h>
#include <openssl/curve25519.h>
#include <openssl/err.h>
#include <openssl/evp.h>
#include <openssl/hkdf.h>
#include <openssl/pool.h>
#include <openssl/ssl.h>

namespace {

using Bytes = std::vector<uint8_t>;

constexpr int kPaired = 0;
constexpr int kNoConnection = 1;
constexpr int kWrongCode = 2;

constexpr uint8_t kVersion = 1;
constexpr uint8_t kSpake2Message = 0;
constexpr uint8_t kPeerInfoMessage = 1;
constexpr size_t kPeerInfoSize = 8192;
constexpr size_t kMaxPayload = 2 * kPeerInfoSize;
constexpr size_t kExportedKeySize = 64;
constexpr size_t kAesKeySize = 16;
constexpr char kExportLabel[] = "adb-label";
constexpr char kClientName[] = "adb pair client";
constexpr char kServerName[] = "adb pair server";
constexpr char kKeyInfo[] = "adb pairing_auth aes-128-gcm key";

Bytes toBytes(JNIEnv *env, jbyteArray array) {
    Bytes out(env->GetArrayLength(array));
    env->GetByteArrayRegion(array, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(out.data()));
    return out;
}

bool writeAll(SSL *ssl, const Bytes &data) {
    size_t sent = 0;
    while (sent < data.size()) {
        int n = SSL_write(ssl, data.data() + sent, static_cast<int>(data.size() - sent));
        if (n <= 0) return false;
        sent += n;
    }
    return true;
}

bool readAll(SSL *ssl, uint8_t *data, size_t size) {
    size_t got = 0;
    while (got < size) {
        int n = SSL_read(ssl, data + got, static_cast<int>(size - got));
        if (n <= 0) return false;
        got += n;
    }
    return true;
}

bool sendMessage(SSL *ssl, uint8_t type, const Bytes &payload) {
    auto size = static_cast<uint32_t>(payload.size());
    Bytes out = {
        kVersion, type, static_cast<uint8_t>(size >> 24), static_cast<uint8_t>(size >> 16),
        static_cast<uint8_t>(size >> 8), static_cast<uint8_t>(size),
    };
    out.insert(out.end(), payload.begin(), payload.end());
    return writeAll(ssl, out);
}

bool readMessage(SSL *ssl, uint8_t type, Bytes *payload) {
    std::array<uint8_t, 6> header{};
    if (!readAll(ssl, header.data(), header.size())) return false;
    uint32_t size = static_cast<uint32_t>(header[2]) << 24 | static_cast<uint32_t>(header[3]) << 16 |
                    static_cast<uint32_t>(header[4]) << 8 | header[5];
    if (header[0] != kVersion || header[1] != type || size == 0 || size > kMaxPayload) return false;
    payload->resize(size);
    return readAll(ssl, payload->data(), size);
}

bool useIdentity(SSL_CTX *ctx, const Bytes &certificate, const Bytes &privateKey) {
    CBS cbs;
    CBS_init(&cbs, privateKey.data(), privateKey.size());
    bssl::UniquePtr<EVP_PKEY> key(EVP_parse_private_key(&cbs));
    bssl::UniquePtr<CRYPTO_BUFFER> own(CRYPTO_BUFFER_new(certificate.data(), certificate.size(), nullptr));
    if (!key || !own) return false;
    CRYPTO_BUFFER *chain[] = {own.get()};
    return SSL_CTX_set_chain_and_key(ctx, chain, 1, key.get(), nullptr) == 1;
}

class Cipher {
public:
    bool init(const Bytes &secret) {
        std::array<uint8_t, kAesKeySize> key{};
        return HKDF(key.data(), key.size(), EVP_sha256(), secret.data(), secret.size(), nullptr, 0,
                    reinterpret_cast<const uint8_t *>(kKeyInfo), sizeof(kKeyInfo) - 1) == 1 &&
               EVP_AEAD_CTX_init(context_.get(), EVP_aead_aes_128_gcm(), key.data(), key.size(),
                                 EVP_AEAD_DEFAULT_TAG_LENGTH, nullptr) == 1;
    }

    bool seal(const Bytes &plain, Bytes *sealed) {
        auto nonce = nonceOf(sealed_++);
        size_t size = 0;
        sealed->resize(plain.size() + EVP_AEAD_max_overhead(EVP_aead_aes_128_gcm()));
        if (EVP_AEAD_CTX_seal(context_.get(), sealed->data(), &size, sealed->size(), nonce.data(), nonce.size(),
                              plain.data(), plain.size(), nullptr, 0) != 1) return false;
        sealed->resize(size);
        return true;
    }

    bool open(const Bytes &sealed, Bytes *plain) {
        auto nonce = nonceOf(opened_++);
        size_t size = 0;
        plain->resize(sealed.size());
        if (EVP_AEAD_CTX_open(context_.get(), plain->data(), &size, plain->size(), nonce.data(), nonce.size(),
                              sealed.data(), sealed.size(), nullptr, 0) != 1) return false;
        plain->resize(size);
        return true;
    }

private:
    static std::array<uint8_t, 12> nonceOf(uint64_t counter) {
        std::array<uint8_t, 12> nonce{};
        memcpy(nonce.data(), &counter, sizeof(counter));
        return nonce;
    }

    bssl::ScopedEVP_AEAD_CTX context_;
    uint64_t sealed_ = 0;
    uint64_t opened_ = 0;
};

int pair(int fd, const Bytes &code, const Bytes &certificate, const Bytes &privateKey, const Bytes &peerInfo) {
    if (peerInfo.size() != kPeerInfoSize) return kNoConnection;
    bssl::UniquePtr<SSL_CTX> ctx(SSL_CTX_new(TLS_with_buffers_method()));
    if (!ctx || !useIdentity(ctx.get(), certificate, privateKey)) return kNoConnection;
    SSL_CTX_set_min_proto_version(ctx.get(), TLS1_3_VERSION);
    SSL_CTX_set_max_proto_version(ctx.get(), TLS1_3_VERSION);
    SSL_CTX_set_custom_verify(ctx.get(), SSL_VERIFY_PEER, [](SSL *, uint8_t *) { return ssl_verify_ok; });

    bssl::UniquePtr<SSL> ssl(SSL_new(ctx.get()));
    if (!ssl || SSL_set_fd(ssl.get(), fd) != 1 || SSL_connect(ssl.get()) != 1) return kNoConnection;

    Bytes password(code);
    password.resize(code.size() + kExportedKeySize);
    if (SSL_export_keying_material(ssl.get(), password.data() + code.size(), kExportedKeySize, kExportLabel,
                                   sizeof(kExportLabel), nullptr, 0, 0) != 1) return kNoConnection;

    bssl::UniquePtr<SPAKE2_CTX> spake(SPAKE2_CTX_new(
        spake2_role_alice, reinterpret_cast<const uint8_t *>(kClientName), sizeof(kClientName),
        reinterpret_cast<const uint8_t *>(kServerName), sizeof(kServerName)));
    Bytes mine(SPAKE2_MAX_MSG_SIZE);
    size_t size = 0;
    if (!spake || SPAKE2_generate_msg(spake.get(), mine.data(), &size, mine.size(), password.data(), password.size()) != 1) {
        return kNoConnection;
    }
    mine.resize(size);

    Bytes theirs;
    if (!sendMessage(ssl.get(), kSpake2Message, mine) || !readMessage(ssl.get(), kSpake2Message, &theirs)) return kNoConnection;

    Bytes secret(SPAKE2_MAX_KEY_SIZE);
    if (SPAKE2_process_msg(spake.get(), secret.data(), &size, secret.size(), theirs.data(), theirs.size()) != 1) return kWrongCode;
    secret.resize(size);

    Cipher cipher;
    Bytes sealed;
    Bytes answer;
    Bytes theirInfo;
    if (!cipher.init(secret) || !cipher.seal(peerInfo, &sealed)) return kNoConnection;
    if (!sendMessage(ssl.get(), kPeerInfoMessage, sealed) || !readMessage(ssl.get(), kPeerInfoMessage, &answer)) return kWrongCode;
    return cipher.open(answer, &theirInfo) && theirInfo.size() == kPeerInfoSize ? kPaired : kWrongCode;
}

}

extern "C" JNIEXPORT jint JNICALL
Java_app_shizutalk_wireless_AdbPairing_pair(JNIEnv *env, jobject, jint fd, jbyteArray code, jbyteArray certificate,
                                            jbyteArray privateKey, jbyteArray peerInfo) {
    timeval timeout{.tv_sec = 10, .tv_usec = 0};
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
    int result = pair(fd, toBytes(env, code), toBytes(env, certificate), toBytes(env, privateKey), toBytes(env, peerInfo));
    ERR_clear_error();
    return result;
}
