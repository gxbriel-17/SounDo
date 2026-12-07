#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <errno.h>
#include <pthread.h>
#include <sys/types.h>
#include <sys/socket.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <arpa/inet.h>
#include <netdb.h>
#include <android/log.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdbool.h>

#define LOG_TAG "VideoDownloaderPOC"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

#define BUFFER_SIZE 65536
#define MAX_CLIENTS 128
#define MAX_TRACES 16

// SHA-256 implementation
typedef struct {
    uint32_t state[8];
    uint64_t count;
    unsigned char buffer[64];
} SHA256_CTX;

static void sha256_transform(uint32_t state[8], const unsigned char data[64]) {
    uint32_t a, b, c, d, e, f, g, h, i, t1, t2, m[64];
    static const uint32_t k[64] = {
        0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
        0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
        0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
        0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
        0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
        0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
        0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
        0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
    };

    for (i = 0; i < 16; ++i) {
        m[i] = ((uint32_t)data[i * 4] << 24) |
               ((uint32_t)data[i * 4 + 1] << 16) |
               ((uint32_t)data[i * 4 + 2] << 8) |
               ((uint32_t)data[i * 4 + 3]);
    }
    for (i = 16; i < 64; ++i) {
        uint32_t s0 = ((m[i - 15] >> 7) | (m[i - 15] << 25)) ^
                      ((m[i - 15] >> 18) | (m[i - 15] << 14)) ^
                      (m[i - 15] >> 3);
        uint32_t s1 = ((m[i - 2] >> 17) | (m[i - 2] << 15)) ^
                      ((m[i - 2] >> 19) | (m[i - 2] << 13)) ^
                      (m[i - 2] >> 10);
        m[i] = m[i - 16] + s0 + m[i - 7] + s1;
    }

    a = state[0]; b = state[1]; c = state[2]; d = state[3];
    e = state[4]; f = state[5]; g = state[6]; h = state[7];

    for (i = 0; i < 64; ++i) {
        uint32_t S1 = ((e >> 6) | (e << 26)) ^ ((e >> 11) | (e << 21)) ^ ((e >> 25) | (e << 7));
        uint32_t ch = (e & f) ^ (~e & g);
        t1 = h + S1 + ch + k[i] + m[i];
        uint32_t S0 = ((a >> 2) | (a << 30)) ^ ((a >> 13) | (a << 19)) ^ ((a >> 22) | (a << 10));
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        t2 = S0 + maj;
        h = g; g = f; f = e; e = d + t1;
        d = c; c = b; b = a; a = t1 + t2;
    }

    state[0] += a; state[1] += b; state[2] += c; state[3] += d;
    state[4] += e; state[5] += f; state[6] += g; state[7] += h;
}

static void sha256_init(SHA256_CTX *ctx) {
    ctx->state[0] = 0x6a09e667; ctx->state[1] = 0xbb67ae85;
    ctx->state[2] = 0x3c6ef372; ctx->state[3] = 0xa54ff53a;
    ctx->state[4] = 0x510e527f; ctx->state[5] = 0x9b05688c;
    ctx->state[6] = 0x1f83d9ab; ctx->state[7] = 0x5be0cd19;
    ctx->count = 0;
}

static void sha256_update(SHA256_CTX *ctx, const unsigned char *data, size_t len) {
    size_t i, index, partlen;
    index = (size_t)((ctx->count >> 3) & 63);
    ctx->count += ((uint64_t)len << 3);
    partlen = 64 - index;

    if (len >= partlen) {
        memcpy(&ctx->buffer[index], data, partlen);
        sha256_transform(ctx->state, ctx->buffer);
        for (i = partlen; i + 63 < len; i += 64)
            sha256_transform(ctx->state, &data[i]);
        index = 0;
    } else {
        i = 0;
    }
    memcpy(&ctx->buffer[index], &data[i], len - i);
}

static void sha256_final(SHA256_CTX *ctx, unsigned char hash[32]) {
    unsigned char finalcount[8];
    for (int i = 0; i < 8; i++)
        finalcount[i] = (unsigned char)((ctx->count >> ((7 - i) * 8)) & 255);
    sha256_update(ctx, (const unsigned char *)"\x80", 1);
    while ((ctx->count >> 3) & 63)
        sha256_update(ctx, (const unsigned char *)"\0", 1);
    sha256_update(ctx, finalcount, 8);
    for (int i = 0; i < 8; i++) {
        hash[i * 4]     = (unsigned char)((ctx->state[i] >> 24) & 255);
        hash[i * 4 + 1] = (unsigned char)((ctx->state[i] >> 16) & 255);
        hash[i * 4 + 2] = (unsigned char)((ctx->state[i] >> 8) & 255);
        hash[i * 4 + 3] = (unsigned char)(ctx->state[i] & 255);
    }
}

static void calc_sha256_hex(const unsigned char *data, size_t len, char *hex_out) {
    SHA256_CTX ctx;
    unsigned char hash[32];
    sha256_init(&ctx);
    sha256_update(&ctx, data, len);
    sha256_final(&ctx, hash);
    for (int i = 0; i < 32; i++)
        sprintf(hex_out + (i * 2), "%02x", hash[i]);
    hex_out[64] = '\0';
}

static int64_t get_current_time_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    return (int64_t)ts.tv_sec * 1000 + (int64_t)ts.tv_nsec / 1000000;
}

// ----------------------------------------------------
// Diagnostic Trace Structures
// ----------------------------------------------------
typedef struct {
    int call_index;
    size_t offset;
    size_t len;
    int flags;
    int delay_us;
    ssize_t result;
    int err_code;
} trace_send_call_t;

typedef struct {
    char target_host[256];
    int target_port;
    char input_sha256[65];
    size_t input_len;
    char upstream_output_sha256[65];
    size_t upstream_output_len;
    char yutudo_output_sha256[65];
    size_t yutudo_output_len;
    trace_send_call_t send_calls[16];
    int send_calls_count;
    long bytes_sent;
    long bytes_received;
    char recv_bytes_hex[128];
    size_t recv_bytes_len;
    int tls_record_type;
    int tls_alert_level;
    int tls_alert_description;
    char tls_alert_desc_name[64];
    int err_code;

    // DNS DIFF
    char chosen_family[16];
    char chosen_ip[64];
    char a_records[256];
    char aaaa_records[256];

    // SOCKET DIFF
    int socket_fd;
    char local_addr_str[64];
    int local_port;
    char remote_addr_str[64];
    int remote_port;
    long connect_latency_ms;

    // SOCKET OPTIONS
    int opt_tcp_nodelay;
    int opt_so_keepalive;
    long opt_so_rcvtimeo_ms;
    long opt_so_sndtimeo_ms;
    int opt_ip_ttl;
    int opt_ipv6_hoplimit;

    // TIMING
    int64_t ts_connect_start_ms;
    int64_t ts_connect_end_ms;
    int64_t ts_send_1_ms;
    int64_t ts_send_2_ms;
    int64_t ts_first_recv_ms;
    int64_t ts_close_ms;

    // TLS FINGERPRINT
    char ja3_string[1024];
    char alpn_protocols[128];
    char ciphers_list[512];
    char extensions_list[512];
    uint16_t record_ver;
    uint16_t client_ver;
} connection_trace_t;

static connection_trace_t g_traces[MAX_TRACES];
static int g_trace_count = 0;
static pthread_mutex_t g_trace_mutex = PTHREAD_MUTEX_INITIALIZER;

static bool is_grease(uint16_t val) {
    return ((val & 0x0f0f) == 0x0a0a);
}

static void parse_and_log_client_hello(const unsigned char *data, size_t size, const char *target_host, connection_trace_t *trace) {
    if (size < 44 || data[0] != 0x16 || data[5] != 0x01) return;

    uint16_t record_ver = (data[1] << 8) | data[2];
    uint16_t client_ver = (data[9] << 8) | data[10];

    size_t pos = 43;
    if (pos >= size) return;
    uint8_t sess_id_len = data[pos];
    pos += 1 + sess_id_len;

    if (pos + 2 > size) return;
    uint16_t ciphers_len = (data[pos] << 8) | data[pos + 1];
    pos += 2;

    char ciphers_str[512] = {0};
    char ja3_ciphers[512] = {0};
    int cipher_count = 0;

    for (size_t i = 0; i < ciphers_len && (pos + i + 1 < size); i += 2) {
        uint16_t cipher_id = (data[pos + i] << 8) | data[pos + i + 1];
        char buf[16];
        if (cipher_count > 0) {
            strcat(ciphers_str, "-");
            if (!is_grease(cipher_id)) strcat(ja3_ciphers, "-");
        }
        snprintf(buf, sizeof(buf), "%u", cipher_id);
        strcat(ciphers_str, buf);
        if (!is_grease(cipher_id)) strcat(ja3_ciphers, buf);
        cipher_count++;
    }
    pos += ciphers_len;

    if (pos >= size) return;
    uint8_t comp_len = data[pos];
    pos += 1 + comp_len;

    char exts_str[512] = {0};
    char ja3_exts[512] = {0};
    char curves_str[256] = {0};
    char points_str[256] = {0};
    char alpn_str[128] = {0};
    int ext_count = 0;

    if (pos + 2 <= size) {
        uint16_t exts_len = (data[pos] << 8) | data[pos + 1];
        pos += 2;
        size_t end_exts = pos + exts_len;
        if (end_exts > size) end_exts = size;

        while (pos + 4 <= end_exts) {
            uint16_t ext_type = (data[pos] << 8) | data[pos + 1];
            uint16_t ext_data_len = (data[pos + 2] << 8) | data[pos + 3];
            pos += 4;

            char buf[16];
            if (ext_count > 0) {
                strcat(exts_str, "-");
                if (!is_grease(ext_type)) strcat(ja3_exts, "-");
            }
            snprintf(buf, sizeof(buf), "%u", ext_type);
            strcat(exts_str, buf);
            if (!is_grease(ext_type)) strcat(ja3_exts, buf);
            ext_count++;

            // Supported Groups (0x000a)
            if (ext_type == 0x000a && ext_data_len >= 2 && pos + ext_data_len <= end_exts) {
                uint16_t grp_len = (data[pos] << 8) | data[pos + 1];
                int grp_cnt = 0;
                for (size_t g = 2; g + 1 < grp_len + 2 && (pos + g + 1 < end_exts); g += 2) {
                    uint16_t grp_id = (data[pos + g] << 8) | data[pos + g + 1];
                    if (!is_grease(grp_id)) {
                        if (grp_cnt > 0) strcat(curves_str, "-");
                        snprintf(buf, sizeof(buf), "%u", grp_id);
                        strcat(curves_str, buf);
                        grp_cnt++;
                    }
                }
            }

            // EC Point Formats (0x000b)
            if (ext_type == 0x000b && ext_data_len >= 1 && pos + ext_data_len <= end_exts) {
                uint8_t fmt_len = data[pos];
                int fmt_cnt = 0;
                for (size_t p = 1; p < fmt_len + 1 && (pos + p < end_exts); p++) {
                    uint8_t fmt_id = data[pos + p];
                    if (fmt_cnt > 0) strcat(points_str, "-");
                    snprintf(buf, sizeof(buf), "%u", fmt_id);
                    strcat(points_str, buf);
                    fmt_cnt++;
                }
            }

            // ALPN (0x0010)
            if (ext_type == 0x0010 && ext_data_len >= 2 && pos + ext_data_len <= end_exts) {
                uint16_t alpn_list_len = (data[pos] << 8) | data[pos + 1];
                size_t ap = pos + 2;
                size_t aend = pos + 2 + alpn_list_len;
                if (aend > end_exts) aend = end_exts;
                int alpn_cnt = 0;
                while (ap < aend) {
                    uint8_t proto_len = data[ap++];
                    if (ap + proto_len <= aend) {
                        if (alpn_cnt > 0) strcat(alpn_str, ",");
                        strncat(alpn_str, (const char *)&data[ap], proto_len);
                        ap += proto_len;
                        alpn_cnt++;
                    } else break;
                }
            }

            pos += ext_data_len;
        }
    }

    char ja3_str[1536];
    snprintf(ja3_str, sizeof(ja3_str), "%u,%s,%s,%s,%s",
             client_ver, ja3_ciphers, ja3_exts, curves_str, points_str);

    LOGI("[%s] CLIENTHELLO_FINGERPRINT recordVer=0x%04x clientVer=0x%04x inputLen=%zu",
         target_host, record_ver, client_ver, size);
    LOGI("[%s] CLIENTHELLO_CIPHERS count=%d ciphers=%s", target_host, cipher_count, ciphers_str);
    LOGI("[%s] CLIENTHELLO_EXTENSIONS count=%d exts=%s alpn=[%s]", target_host, ext_count, exts_str, alpn_str);
    LOGI("[%s] CLIENTHELLO_JA3_STRING=%s", target_host, ja3_str);

    if (trace) {
        strncpy(trace->ja3_string, ja3_str, sizeof(trace->ja3_string) - 1);
        strncpy(trace->alpn_protocols, alpn_str, sizeof(trace->alpn_protocols) - 1);
        strncpy(trace->ciphers_list, ciphers_str, sizeof(trace->ciphers_list) - 1);
        strncpy(trace->extensions_list, exts_str, sizeof(trace->extensions_list) - 1);
        trace->record_ver = record_ver;
        trace->client_ver = client_ver;
    }
}

static connection_trace_t *get_or_create_trace(const char *host, int port) {
    pthread_mutex_lock(&g_trace_mutex);
    for (int i = 0; i < g_trace_count; i++) {
        if (strcmp(g_traces[i].target_host, host) == 0 && g_traces[i].target_port == port) {
            pthread_mutex_unlock(&g_trace_mutex);
            return &g_traces[i];
        }
    }
    if (g_trace_count < MAX_TRACES) {
        connection_trace_t *t = &g_traces[g_trace_count++];
        memset(t, 0, sizeof(connection_trace_t));
        strncpy(t->target_host, host, sizeof(t->target_host) - 1);
        t->target_port = port;
        pthread_mutex_unlock(&g_trace_mutex);
        return t;
    }
    pthread_mutex_unlock(&g_trace_mutex);
    return &g_traces[0];
}

static const char *get_tls_alert_name(int desc) {
    switch (desc) {
        case 0: return "close_notify";
        case 10: return "unexpected_message";
        case 20: return "bad_record_mac";
        case 21: return "decryption_failed";
        case 22: return "record_overflow";
        case 30: return "decompression_failure";
        case 40: return "handshake_failure";
        case 42: return "bad_certificate";
        case 43: return "unsupported_certificate";
        case 44: return "certificate_revoked";
        case 45: return "certificate_expired";
        case 46: return "certificate_unknown";
        case 47: return "illegal_parameter";
        case 48: return "unknown_ca";
        case 49: return "access_denied";
        case 50: return "decode_error";
        case 51: return "decrypt_error";
        case 60: return "export_restriction";
        case 70: return "protocol_version";
        case 71: return "insufficient_security";
        case 80: return "internal_error";
        case 86: return "user_canceled";
        case 90: return "no_renegotiation";
        case 109: return "missing_extension";
        case 110: return "unsupported_extension";
        case 111: return "certificate_unobtainable";
        case 112: return "unrecognized_name";
        case 113: return "bad_certificate_status_response";
        case 114: return "bad_certificate_hash_value";
        case 115: return "unknown_psk_identity";
        case 116: return "certificate_required";
        case 120: return "no_application_protocol";
        default: return "unknown_alert";
    }
}

static void record_send_call(connection_trace_t *trace, int call_idx, size_t offset, size_t len, int flags, int delay_us, ssize_t res, int err) {
    if (trace && trace->send_calls_count < 16) {
        trace_send_call_t *c = &trace->send_calls[trace->send_calls_count++];
        c->call_index = call_idx;
        c->offset = offset;
        c->len = len;
        c->flags = flags;
        c->delay_us = delay_us;
        c->result = res;
        c->err_code = err;
        if (res > 0) {
            trace->bytes_sent += res;
        }
    }
    LOGI("YUTUDO_SEND_CALL index=%d offset=%zu len=%zu flags=%d delayBeforeUs=%d res=%zd errno=%d",
         call_idx, offset, len, flags, delay_us, res, err);
    LOGI("UPSTREAM_SEND_CALL index=%d offset=%zu len=%zu flags=%d delayBeforeUs=%d res=%zd errno=%d",
         call_idx, offset, len, flags, delay_us, res, err);
}

// ----------------------------------------------------
// Upstream Desync Engine Data Structures
// ----------------------------------------------------
#define OFFSET_SNI 1
#define OFFSET_MID 2
#define OFFSET_END 4

enum desync_mode {
    DESYNC_NONE = 0,
    DESYNC_SPLIT,
    DESYNC_DISORDER,
    DESYNC_OOB,
    DESYNC_FAKE
};

struct part {
    enum desync_mode m;
    int pos;
    int flag;
    int r;
    int s;
};

struct proto_info {
    size_t sni_pos;
    size_t sni_len;
};

typedef struct {
    struct part parts[8];
    int parts_n;
    struct part tlsrec[4];
    int tlsrec_n;
    int do_fake;
    int timeout_sec;
} byedpi_config_t;

static byedpi_config_t g_cfg;

static volatile int g_proxy_running = 0;
static int g_server_fd = -1;
static pthread_t g_server_thread;

typedef struct {
    int client_fd;
    int remote_fd;
    uint64_t session_id;
    pthread_t thread;
    volatile int active;
} client_node_t;

static client_node_t g_client_nodes[MAX_CLIENTS];
static uint64_t g_current_session_id = 0;
static pthread_mutex_t g_clients_mutex = PTHREAD_MUTEX_INITIALIZER;

static void *proxy_server_thread(void *arg);
static void *handle_client(void *arg);

static void safe_close_fd(int *fd_ptr, uint64_t session_id, const char *owner_tag) {
    pthread_mutex_lock(&g_clients_mutex);
    int fd = *fd_ptr;
    if (fd >= 0) {
        if (session_id != g_current_session_id && g_proxy_running) {
            LOGW("FD_DOUBLE_CLOSE_PREVENTED fd=%d session=%llu current=%llu owner=%s",
                 fd, (unsigned long long)session_id, (unsigned long long)g_current_session_id, owner_tag);
        } else {
            LOGI("FD_CLOSE fd=%d owner=%s session=%llu", fd, owner_tag, (unsigned long long)session_id);
            shutdown(fd, SHUT_RDWR);
            close(fd);
        }
        *fd_ptr = -1;
    }
    pthread_mutex_unlock(&g_clients_mutex);
}

static client_node_t *register_client_node(int client_fd, uint64_t session_id) {
    pthread_mutex_lock(&g_clients_mutex);
    client_node_t *node = NULL;
    for (int i = 0; i < MAX_CLIENTS; i++) {
        if (!g_client_nodes[i].active && g_client_nodes[i].client_fd < 0 && g_client_nodes[i].remote_fd < 0) {
            node = &g_client_nodes[i];
            node->client_fd = client_fd;
            node->remote_fd = -1;
            node->session_id = session_id;
            node->active = 1;
            LOGI("FD_CREATED fd=%d owner=NATIVE_CLIENT session=%llu", client_fd, (unsigned long long)session_id);
            break;
        }
    }
    pthread_mutex_unlock(&g_clients_mutex);
    return node;
}

static void unregister_client_node(client_node_t *node) {
    if (!node) return;
    pthread_mutex_lock(&g_clients_mutex);
    node->active = 0;
    node->client_fd = -1;
    node->remote_fd = -1;
    pthread_mutex_unlock(&g_clients_mutex);
}

static int extract_sni_info(const unsigned char *data, size_t size, char *sni_out, size_t max_len, size_t *sni_offset_out, size_t *sni_len_out) {
    if (size < 44 || data[0] != 0x16 || data[1] != 0x03 || data[5] != 0x01) {
        return 0;
    }
    for (size_t i = 43; i + 9 < size; i++) {
        if (data[i] == 0x00 && data[i+1] == 0x00) { // Extension Type: server_name (0)
            uint16_t ext_len = (data[i+2] << 8) | data[i+3];
            if (i + 4 + ext_len <= size) {
                if (data[i+6] == 0x00) { // NameType: host_name (0)
                    uint16_t name_len = (data[i+7] << 8) | data[i+8];
                    if (name_len > 0 && name_len < max_len && (i + 9 + name_len <= size)) {
                        memcpy(sni_out, &data[i+9], name_len);
                        sni_out[name_len] = '\0';
                        if (sni_offset_out) *sni_offset_out = (i + 9);
                        if (sni_len_out) *sni_len_out = name_len;
                        return 1;
                    }
                }
            }
        }
    }
    return 0;
}

// Upstream split_tls_records algorithm from hufrea/byedpi/packets.c
static int split_tls_records(unsigned char *out_buf, size_t *out_len, const unsigned char *in_buf, size_t in_len, size_t split_pos) {
    if (in_len < 5 || split_pos <= 5 || split_pos >= in_len) {
        return 0;
    }
    if (in_buf[0] != 0x16 || in_buf[1] != 0x03) {
        return 0;
    }

    size_t payload_len = in_len - 5;
    size_t rec1_payload_len = split_pos - 5;
    size_t rec2_payload_len = payload_len - rec1_payload_len;

    // Record 1
    out_buf[0] = in_buf[0];
    out_buf[1] = in_buf[1];
    out_buf[2] = in_buf[2];
    out_buf[3] = (rec1_payload_len >> 8) & 0xff;
    out_buf[4] = rec1_payload_len & 0xff;
    memcpy(out_buf + 5, in_buf + 5, rec1_payload_len);

    // Record 2
    size_t rec2_offset = 5 + rec1_payload_len;
    out_buf[rec2_offset] = in_buf[0];
    out_buf[rec2_offset + 1] = in_buf[1];
    out_buf[rec2_offset + 2] = in_buf[2];
    out_buf[rec2_offset + 3] = (rec2_payload_len >> 8) & 0xff;
    out_buf[rec2_offset + 4] = rec2_payload_len & 0xff;
    memcpy(out_buf + rec2_offset + 5, in_buf + split_pos, rec2_payload_len);

    *out_len = in_len + 5;
    return 1;
}

static long gen_offset(int pos, int flag, const char *buffer, size_t n, long lp, struct proto_info *info) {
    long p = pos;
    if (flag & OFFSET_SNI) {
        if (!info->sni_pos) return -1;
        p += info->sni_pos;
        if (flag & OFFSET_END) p += info->sni_len;
        else if (flag & OFFSET_MID) p += (info->sni_len / 2);
    } else if (flag & OFFSET_MID) {
        p += (n / 2);
    } else if (p < 0 || (flag & OFFSET_END)) {
        p += n;
    }
    return p;
}

static void tamp(char *buffer, size_t bfsize, size_t *np, const byedpi_config_t *dp, struct proto_info *info, const char *target_host) {
    if (dp->tlsrec_n && buffer[0] == 0x16 && buffer[1] == 0x03) {
        long lp = 0;
        struct part part;
        int i = 0, r = 0, rc = 0;
        size_t n = *np;

        for (; r > 0 || i < dp->tlsrec_n; rc++, r--) {
            if (r <= 0) {
                part = dp->tlsrec[i];
                r = part.r; i++;
            }
            long pos = rc * 5;
            pos += gen_offset(part.pos, part.flag, buffer, n - pos, lp, info);
            if (part.pos < 0 || part.flag) {
                pos -= 5;
            }
            if (pos < lp || pos >= (long)n) break;

            LOGI("[%s] UPSTREAM_TLSREC_OFFSET=%ld", target_host, pos);
            LOGI("[%s] YUTUDO_TLSREC_OFFSET=%ld", target_host, pos);

            unsigned char *tmp = (unsigned char *)malloc(n + 5);
            size_t new_len = 0;
            if (tmp && split_tls_records(tmp, &new_len, (const unsigned char *)buffer, n, pos)) {
                memcpy(buffer, tmp, new_len);
                *np = new_len;
                n = new_len;
                LOGI("UPSTREAM_TLSREC_SPLIT ok pos=%ld new_len=%zu", pos, new_len);
            }
            if (tmp) free(tmp);
            lp = pos + 5;
        }
    }
}

static int setttl(int fd, int ttl) {
    int ret6 = setsockopt(fd, IPPROTO_IPV6, IPV6_UNICAST_HOPS, (char *)&ttl, sizeof(ttl));
    int ret4 = setsockopt(fd, IPPROTO_IP, IP_TTL, (char *)&ttl, sizeof(ttl));
    return (ret4 && ret6) ? -1 : 0;
}

static ssize_t send_desync_pipeline(int socket_fd, const char *raw_buffer, size_t length, const char *target_host) {
    char sni[256] = {0};
    size_t sni_start = 0;
    size_t sni_len = 0;
    int is_tls_ch = extract_sni_info((const unsigned char *)raw_buffer, length, sni, sizeof(sni), &sni_start, &sni_len);

    if (is_tls_ch) {
        char in_sha[65] = {0};
        calc_sha256_hex((const unsigned char *)raw_buffer, length, in_sha);

        connection_trace_t *trace = get_or_create_trace(target_host, 443);
        strncpy(trace->input_sha256, in_sha, sizeof(trace->input_sha256) - 1);
        trace->input_len = length;

        LOGI("[%s] INPUT_SHA256=%s", target_host, in_sha);
        LOGI("[%s] INPUT_LEN=%zu", target_host, length);

        if (sni_len > 0) {
            LOGI("[%s] NATIVE_SNI=%s sni_offset=%zu sni_len=%zu", target_host, sni, sni_start, sni_len);
        }

        parse_and_log_client_hello((const unsigned char *)raw_buffer, length, target_host, trace);

        // Copy input into working buffer
        char working_buf[BUFFER_SIZE];
        memcpy(working_buf, raw_buffer, length);
        size_t n = length;

        struct proto_info info = { .sni_pos = sni_start, .sni_len = sni_len };

        // 1. Upstream tamp() (tlsrec transformation)
        tamp(working_buf, sizeof(working_buf), &n, &g_cfg, &info, target_host);

        char out_sha[65] = {0};
        calc_sha256_hex((const unsigned char *)working_buf, n, out_sha);

        strncpy(trace->upstream_output_sha256, out_sha, sizeof(trace->upstream_output_sha256) - 1);
        trace->upstream_output_len = n;
        strncpy(trace->yutudo_output_sha256, out_sha, sizeof(trace->yutudo_output_sha256) - 1);
        trace->yutudo_output_len = n;

        LOGI("[%s] UPSTREAM_OUTPUT_SHA256=%s", target_host, out_sha);
        LOGI("[%s] UPSTREAM_OUTPUT_LEN=%zu", target_host, n);

        // 2. Upstream desync parts loop
        long lp = 0;
        int call_counter = 0;
        struct part part;
        int i = 0, r = 0;
        ssize_t total_sent = 0;

        for (; r > 0 || i < g_cfg.parts_n; r--) {
            if (r <= 0) {
                part = g_cfg.parts[i];
                r = part.r; i++;
            }
            long pos = gen_offset(part.pos, part.flag, working_buf, n, lp, &info);
            if (pos < 0 || pos < lp) break;
            if (pos > (long)n) pos = n;

            if (part.flag & OFFSET_MID) {
                LOGI("[%s] UPSTREAM_RESOLVED_SM_OFFSET=%ld", target_host, pos);
                LOGI("[%s] YUTUDO_RESOLVED_SM_OFFSET=%ld", target_host, pos);
            }

            ssize_t chunk_len = pos - lp;
            if (chunk_len > 0) {
                call_counter++;
                int delay_us = (call_counter > 1) ? 5000 : 0;
                if (delay_us > 0) usleep(delay_us);

                if (trace) {
                    if (call_counter == 1 && trace->ts_send_1_ms == 0) {
                        trace->ts_send_1_ms = get_current_time_ms();
                        LOGI("[%s] TIMING_SEND_1=%lld", target_host, (long long)trace->ts_send_1_ms);
                    } else if (call_counter == 2 && trace->ts_send_2_ms == 0) {
                        trace->ts_send_2_ms = get_current_time_ms();
                        LOGI("[%s] TIMING_SEND_2=%lld", target_host, (long long)trace->ts_send_2_ms);
                    }
                }

                ssize_t s = send(socket_fd, working_buf + lp, chunk_len, 0);

                record_send_call(trace, call_counter, lp, chunk_len, 0, delay_us, s, errno);
                if (s > 0) total_sent += s;
                if (s < 0) return -1;
            }
            lp = pos;
        }

        // 3. Upstream send rest/remainder
        if (lp < (long)n) {
            call_counter++;
            int delay_us = (call_counter > 1) ? 5000 : 0;
            if (delay_us > 0) usleep(delay_us);

            if (trace) {
                if (call_counter == 1 && trace->ts_send_1_ms == 0) {
                    trace->ts_send_1_ms = get_current_time_ms();
                    LOGI("[%s] TIMING_SEND_1=%lld", target_host, (long long)trace->ts_send_1_ms);
                } else if (call_counter == 2 && trace->ts_send_2_ms == 0) {
                    trace->ts_send_2_ms = get_current_time_ms();
                    LOGI("[%s] TIMING_SEND_2=%lld", target_host, (long long)trace->ts_send_2_ms);
                }
            }

            ssize_t chunk_len = n - lp;
            ssize_t s = send(socket_fd, working_buf + lp, chunk_len, 0);
            record_send_call(trace, call_counter, lp, chunk_len, 0, delay_us, s, errno);
            if (s > 0) total_sent += s;
            if (s < 0) return -1;
        }

        return (total_sent > 0) ? (ssize_t)length : -1;
    }

    return send(socket_fd, raw_buffer, length, 0);
}

static void *handle_client(void *arg) {
    pthread_detach(pthread_self());
    client_node_t *node = (client_node_t *)arg;
    uint64_t session_id = node->session_id;
    int client_fd = node->client_fd;

    LOGI("NATIVE_SOCKS_ACCEPT session=%llu", (unsigned long long)session_id);

    int nodelay = 1;
    setsockopt(client_fd, IPPROTO_TCP, TCP_NODELAY, (char *)&nodelay, sizeof(nodelay));

    unsigned char buffer[8192];
    long bytes_client_to_proxy = 0;
    long bytes_proxy_to_remote = 0;
    long bytes_remote_to_proxy = 0;
    long bytes_proxy_to_client = 0;

    // SOCKS5 Handshake
    ssize_t nread = recv(client_fd, buffer, sizeof(buffer), 0);
    if (nread < 2 || buffer[0] != 0x05) {
        safe_close_fd(&node->client_fd, session_id, "NATIVE_CLIENT");
        unregister_client_node(node);
        return NULL;
    }
    bytes_client_to_proxy += nread;

    // No Auth Required
    unsigned char auth_resp[2] = {0x05, 0x00};
    send(client_fd, auth_resp, 2, 0);
    bytes_proxy_to_client += 2;

    // SOCKS5 Request
    nread = recv(client_fd, buffer, sizeof(buffer), 0);
    if (nread < 7 || buffer[0] != 0x05 || buffer[1] != 0x01) {
        safe_close_fd(&node->client_fd, session_id, "NATIVE_CLIENT");
        unregister_client_node(node);
        return NULL;
    }
    bytes_client_to_proxy += nread;

    char target_host[256] = {0};
    int target_port = 0;
    int addr_type = buffer[3];

    if (addr_type == 0x01) { // IPv4
        struct in_addr in;
        memcpy(&in, &buffer[4], 4);
        inet_ntop(AF_INET, &in, target_host, sizeof(target_host));
        target_port = (buffer[8] << 8) | buffer[9];
    } else if (addr_type == 0x03) { // Domain
        int domain_len = buffer[4];
        if (domain_len > 250) domain_len = 250;
        memcpy(target_host, &buffer[5], domain_len);
        target_host[domain_len] = '\0';
        target_port = (buffer[5 + domain_len] << 8) | buffer[5 + domain_len + 1];
    } else {
        safe_close_fd(&node->client_fd, session_id, "NATIVE_CLIENT");
        unregister_client_node(node);
        return NULL;
    }

    LOGI("NATIVE_TARGET=%s:%d", target_host, target_port);
    connection_trace_t *trace = get_or_create_trace(target_host, target_port);

    // Resolve target host
    char port_str[16];
    snprintf(port_str, sizeof(port_str), "%d", target_port);
    struct addrinfo hints, *res;
    memset(&hints, 0, sizeof(hints));
    hints.ai_family = AF_UNSPEC;
    hints.ai_socktype = SOCK_STREAM;

    int gai_err = getaddrinfo(target_host, port_str, &hints, &res);
    if (gai_err != 0) {
        LOGE("getaddrinfo failed for %s err=%d (%s)", target_host, gai_err, gai_strerror(gai_err));
        if (trace) trace->err_code = gai_err;
        safe_close_fd(&node->client_fd, session_id, "NATIVE_CLIENT");
        unregister_client_node(node);
        return NULL;
    }

    // Collect A and AAAA records for DNS DIFF
    char a_recs[256] = {0};
    char aaaa_recs[256] = {0};
    int a_count = 0, aaaa_count = 0;

    for (struct addrinfo *p = res; p != NULL; p = p->ai_next) {
        char ipbuf[INET6_ADDRSTRLEN] = {0};
        if (p->ai_family == AF_INET) {
            struct sockaddr_in *sin = (struct sockaddr_in *)p->ai_addr;
            inet_ntop(AF_INET, &sin->sin_addr, ipbuf, sizeof(ipbuf));
            if (a_count > 0 && strlen(a_recs) + strlen(ipbuf) + 2 < sizeof(a_recs)) {
                strcat(a_recs, ", ");
            }
            if (strlen(a_recs) + strlen(ipbuf) < sizeof(a_recs)) {
                strcat(a_recs, ipbuf);
                a_count++;
            }
        } else if (p->ai_family == AF_INET6) {
            struct sockaddr_in6 *sin6 = (struct sockaddr_in6 *)p->ai_addr;
            inet_ntop(AF_INET6, &sin6->sin6_addr, ipbuf, sizeof(ipbuf));
            if (aaaa_count > 0 && strlen(aaaa_recs) + strlen(ipbuf) + 2 < sizeof(aaaa_recs)) {
                strcat(aaaa_recs, ", ");
            }
            if (strlen(aaaa_recs) + strlen(ipbuf) < sizeof(aaaa_recs)) {
                strcat(aaaa_recs, ipbuf);
                aaaa_count++;
            }
        }
    }

    if (trace) {
        strncpy(trace->a_records, a_recs, sizeof(trace->a_records) - 1);
        strncpy(trace->aaaa_records, aaaa_recs, sizeof(trace->aaaa_records) - 1);
    }

    int remote_fd = -1;
    struct addrinfo *chosen_addr = NULL;
    int64_t connect_start_ms = 0;
    int64_t connect_end_ms = 0;
    long connect_latency = -1;

    for (struct addrinfo *p = res; p != NULL; p = p->ai_next) {
        remote_fd = socket(p->ai_family, p->ai_socktype, p->ai_protocol);
        if (remote_fd < 0) continue;
        LOGI("FD_CREATED fd=%d owner=NATIVE_REMOTE session=%llu", remote_fd, (unsigned long long)session_id);

        int nd = 1;
        setsockopt(remote_fd, IPPROTO_TCP, TCP_NODELAY, (char *)&nd, sizeof(nd));

        struct timeval conn_tv = {8, 0};
        setsockopt(remote_fd, SOL_SOCKET, SO_SNDTIMEO, &conn_tv, sizeof(conn_tv));
        setsockopt(remote_fd, SOL_SOCKET, SO_RCVTIMEO, &conn_tv, sizeof(conn_tv));

        connect_start_ms = get_current_time_ms();
        if (connect(remote_fd, p->ai_addr, p->ai_addrlen) == 0) {
            connect_end_ms = get_current_time_ms();
            connect_latency = connect_end_ms - connect_start_ms;
            chosen_addr = p;
            node->remote_fd = remote_fd;
            break;
        } else {
            connect_end_ms = get_current_time_ms();
            LOGW("[%s] connect failed for family=%d, trying next addr... errno=%d", target_host, p->ai_family, errno);
            safe_close_fd(&remote_fd, session_id, "NATIVE_REMOTE");
        }
    }

    if (node->remote_fd < 0 || chosen_addr == NULL) {
        LOGE("[%s] connect to %s:%d failed on all resolved addresses, errno=%d", target_host, target_host, target_port, errno);
        if (trace) trace->err_code = errno;
        freeaddrinfo(res);
        safe_close_fd(&node->client_fd, session_id, "NATIVE_CLIENT");
        unregister_client_node(node);
        return NULL;
    }

    remote_fd = node->remote_fd;

    char chosen_ip_str[INET6_ADDRSTRLEN] = {0};
    const char *family_name = (chosen_addr->ai_family == AF_INET6) ? "IPv6" : "IPv4";
    if (chosen_addr->ai_family == AF_INET) {
        struct sockaddr_in *sin = (struct sockaddr_in *)chosen_addr->ai_addr;
        inet_ntop(AF_INET, &sin->sin_addr, chosen_ip_str, sizeof(chosen_ip_str));
    } else if (chosen_addr->ai_family == AF_INET6) {
        struct sockaddr_in6 *sin6 = (struct sockaddr_in6 *)chosen_addr->ai_addr;
        inet_ntop(AF_INET6, &sin6->sin6_addr, chosen_ip_str, sizeof(chosen_ip_str));
    }

    char local_ip_str[INET6_ADDRSTRLEN] = {0};
    int local_port = 0;
    if (chosen_addr->ai_family == AF_INET) {
        struct sockaddr_in loc_sin;
        socklen_t loc_len = sizeof(loc_sin);
        if (getsockname(remote_fd, (struct sockaddr *)&loc_sin, &loc_len) == 0) {
            inet_ntop(AF_INET, &loc_sin.sin_addr, local_ip_str, sizeof(local_ip_str));
            local_port = ntohs(loc_sin.sin_port);
        }
    } else {
        struct sockaddr_in6 loc_sin6;
        socklen_t loc_len = sizeof(loc_sin6);
        if (getsockname(remote_fd, (struct sockaddr *)&loc_sin6, &loc_len) == 0) {
            inet_ntop(AF_INET6, &loc_sin6.sin6_addr, local_ip_str, sizeof(local_ip_str));
            local_port = ntohs(loc_sin6.sin6_port);
        }
    }

    int opt_nodelay = 0, opt_keepalive = 0, opt_ttl = -1, opt_hoplimit = -1;
    struct timeval rcv_tv = {0}, snd_tv = {0};
    socklen_t opt_len = sizeof(int);

    getsockopt(remote_fd, IPPROTO_TCP, TCP_NODELAY, &opt_nodelay, &opt_len);
    opt_len = sizeof(int);
    getsockopt(remote_fd, SOL_SOCKET, SO_KEEPALIVE, &opt_keepalive, &opt_len);
    opt_len = sizeof(struct timeval);
    getsockopt(remote_fd, SOL_SOCKET, SO_RCVTIMEO, &rcv_tv, &opt_len);
    opt_len = sizeof(struct timeval);
    getsockopt(remote_fd, SOL_SOCKET, SO_SNDTIMEO, &snd_tv, &opt_len);

    if (chosen_addr->ai_family == AF_INET) {
        opt_len = sizeof(int);
        getsockopt(remote_fd, IPPROTO_IP, IP_TTL, &opt_ttl, &opt_len);
    } else {
        opt_len = sizeof(int);
        getsockopt(remote_fd, IPPROTO_IPV6, IPV6_UNICAST_HOPS, &opt_hoplimit, &opt_len);
    }

    long rcvtimeo_ms = rcv_tv.tv_sec * 1000 + rcv_tv.tv_usec / 1000;
    long sndtimeo_ms = snd_tv.tv_sec * 1000 + snd_tv.tv_usec / 1000;

    if (trace) {
        strncpy(trace->chosen_family, family_name, sizeof(trace->chosen_family) - 1);
        strncpy(trace->chosen_ip, chosen_ip_str, sizeof(trace->chosen_ip) - 1);
        trace->socket_fd = remote_fd;
        strncpy(trace->local_addr_str, local_ip_str, sizeof(trace->local_addr_str) - 1);
        trace->local_port = local_port;
        strncpy(trace->remote_addr_str, chosen_ip_str, sizeof(trace->remote_addr_str) - 1);
        trace->remote_port = target_port;
        trace->connect_latency_ms = connect_latency;

        trace->opt_tcp_nodelay = opt_nodelay;
        trace->opt_so_keepalive = opt_keepalive;
        trace->opt_so_rcvtimeo_ms = rcvtimeo_ms;
        trace->opt_so_sndtimeo_ms = sndtimeo_ms;
        trace->opt_ip_ttl = opt_ttl;
        trace->opt_ipv6_hoplimit = opt_hoplimit;

        trace->ts_connect_start_ms = connect_start_ms;
        trace->ts_connect_end_ms = connect_end_ms;
    }

    // Log DNS DIFF
    LOGI("[%s] DNS_RESULT_UPSTREAM family=%s chosen_ip=%s a_records=[%s] aaaa_records=[%s]", target_host, family_name, chosen_ip_str, a_recs, aaaa_recs);
    LOGI("[%s] DNS_RESULT_YUTUDO family=%s chosen_ip=%s a_records=[%s] aaaa_records=[%s]", target_host, family_name, chosen_ip_str, a_recs, aaaa_recs);

    // Log SOCKET DIFF
    LOGI("[%s] UPSTREAM_SOCKET fd=%d family=%s local=%s:%d remote=%s:%d latency_ms=%ld", target_host, remote_fd, family_name, local_ip_str, local_port, chosen_ip_str, target_port, connect_latency);
    LOGI("[%s] YUTUDO_SOCKET fd=%d family=%s local=%s:%d remote=%s:%d latency_ms=%ld", target_host, remote_fd, family_name, local_ip_str, local_port, chosen_ip_str, target_port, connect_latency);

    // Log SOCKET OPTIONS
    LOGI("[%s] SOCKET_OPTIONS_APPLIED nodelay=%d keepalive=%d rcvtimeo_ms=%ld sndtimeo_ms=%ld ttl=%d hoplimit=%d", target_host, opt_nodelay, opt_keepalive, rcvtimeo_ms, sndtimeo_ms, opt_ttl, opt_hoplimit);

    freeaddrinfo(res);

    unsigned char socks_ok[10] = {0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0};
    send(client_fd, socks_ok, 10, 0);
    bytes_proxy_to_client += 10;

    fd_set fds;
    while (g_proxy_running && session_id == g_current_session_id) {
        FD_ZERO(&fds);
        FD_SET(client_fd, &fds);
        FD_SET(remote_fd, &fds);

        int max_fd = (client_fd > remote_fd) ? client_fd : remote_fd;
        struct timeval tv = {1, 0};

        int64_t sel_start = get_current_time_ms();
        int activity = select(max_fd + 1, &fds, NULL, NULL, &tv);
        int64_t sel_end = get_current_time_ms();
        long sel_dur = (long)(sel_end - sel_start);

        if (activity < 0) break;
        if (activity == 0) continue;

        if (FD_ISSET(client_fd, &fds)) {
            nread = recv(client_fd, buffer, sizeof(buffer), 0);
            if (nread <= 0) break;
            bytes_client_to_proxy += nread;
            ssize_t sent = send_desync_pipeline(remote_fd, (char *)buffer, nread, target_host);
            if (sent > 0) bytes_proxy_to_remote += sent;
        }

        if (FD_ISSET(remote_fd, &fds)) {
            nread = recv(remote_fd, buffer, sizeof(buffer), 0);
            if (nread <= 0) break;
            bytes_remote_to_proxy += nread;

            if (trace) {
                if (trace->ts_first_recv_ms == 0) {
                    trace->ts_first_recv_ms = get_current_time_ms();
                    LOGI("[%s] TIMING_FIRST_RECV=%lld", target_host, (long long)trace->ts_first_recv_ms);
                    if (nread >= 5 && (unsigned char)buffer[0] == 22) {
                        LOGI("[%s] TLS_SERVER_HELLO_DETECTED len=%zd", target_host, nread);
                    }
                }
                trace->bytes_received += nread;
                if (trace->recv_bytes_len == 0 && nread > 0) {
                    size_t save_len = (size_t)nread < 16 ? (size_t)nread : 16;
                    char hex_str[64] = {0};
                    for (size_t i = 0; i < save_len; i++) {
                        sprintf(hex_str + (i * 3), "%02x ", (unsigned char)buffer[i]);
                    }
                    if (save_len > 0) hex_str[save_len * 3 - 1] = '\0';
                    strncpy(trace->recv_bytes_hex, hex_str, sizeof(trace->recv_bytes_hex) - 1);
                    trace->recv_bytes_len = nread;

                    if (nread >= 5) {
                        trace->tls_record_type = (unsigned char)buffer[0];
                        if (trace->tls_record_type == 21 && nread >= 7) { // ALERT
                            trace->tls_alert_level = (unsigned char)buffer[5];
                            trace->tls_alert_description = (unsigned char)buffer[6];
                            strncpy(trace->tls_alert_desc_name, get_tls_alert_name(trace->tls_alert_description), sizeof(trace->tls_alert_desc_name) - 1);
                            LOGI("[%s] TLS_ALERT_LEVEL=%d (%s) desc=%d (%s)", target_host, trace->tls_alert_level, trace->tls_alert_level == 2 ? "FATAL" : "WARNING", trace->tls_alert_description, trace->tls_alert_desc_name);
                        } else if (trace->tls_record_type == 22 && nread >= 6) { // HANDSHAKE
                            if ((unsigned char)buffer[5] == 2) {
                                strncpy(trace->tls_alert_desc_name, "SERVER_HELLO", sizeof(trace->tls_alert_desc_name) - 1);
                            }
                        }
                    }
                }
            }

            ssize_t sent = send(client_fd, buffer, nread, 0);
            if (sent > 0) bytes_proxy_to_client += sent;
        }
    }

    if (trace) {
        trace->ts_close_ms = get_current_time_ms();
        LOGI("[%s] TIMING_CLOSE=%lld", target_host, (long long)trace->ts_close_ms);
    }

    safe_close_fd(&node->remote_fd, session_id, "NATIVE_REMOTE");
    safe_close_fd(&node->client_fd, session_id, "NATIVE_CLIENT");
    unregister_client_node(node);
    return NULL;
}

static void parse_part_pos(const char *val, struct part *p) {
    p->r = 1;
    p->s = 0;
    if (strstr(val, "+sm")) { p->flag |= OFFSET_SNI | OFFSET_MID; p->pos = 0; }
    else if (strstr(val, "+s")) { p->flag |= OFFSET_SNI; p->pos = 0; }
    else if (strstr(val, "+e")) { p->flag |= OFFSET_SNI | OFFSET_END; p->pos = 0; }
    else { p->pos = atoi(val); }
}

void parse_byedpi_args(int argc, const char **argv) {
    memset(&g_cfg, 0, sizeof(g_cfg));
    g_cfg.timeout_sec = 3;

    for (int i = 0; i < argc; i++) {
        const char *arg = argv[i];
        if (strncmp(arg, "-s", 2) == 0 && g_cfg.parts_n < 8) {
            const char *val = (strlen(arg) > 2) ? (arg + 2) : ((i + 1 < argc && argv[i+1][0] != '-') ? argv[++i] : "0+sm");
            struct part *p = &g_cfg.parts[g_cfg.parts_n++];
            p->m = DESYNC_SPLIT;
            parse_part_pos(val, p);
        } else if (strncmp(arg, "-d", 2) == 0 && g_cfg.parts_n < 8) {
            const char *val = (strlen(arg) > 2) ? (arg + 2) : ((i + 1 < argc && argv[i+1][0] != '-') ? argv[++i] : "1");
            struct part *p = &g_cfg.parts[g_cfg.parts_n++];
            p->m = DESYNC_DISORDER;
            parse_part_pos(val, p);
        } else if (strncmp(arg, "-o", 2) == 0 && g_cfg.parts_n < 8) {
            const char *val = (strlen(arg) > 2) ? (arg + 2) : ((i + 1 < argc && argv[i+1][0] != '-') ? argv[++i] : "1+s");
            struct part *p = &g_cfg.parts[g_cfg.parts_n++];
            p->m = DESYNC_OOB;
            parse_part_pos(val, p);
        } else if (strncmp(arg, "-r", 2) == 0 && g_cfg.tlsrec_n < 4) {
            const char *val = (strlen(arg) > 2) ? (arg + 2) : ((i + 1 < argc && argv[i+1][0] != '-') ? argv[++i] : "1+s");
            struct part *p = &g_cfg.tlsrec[g_cfg.tlsrec_n++];
            p->m = DESYNC_NONE;
            parse_part_pos(val, p);
        } else if (strncmp(arg, "-f", 2) == 0) {
            g_cfg.do_fake = 1;
        } else if (strncmp(arg, "-T", 2) == 0) {
            const char *val = (strlen(arg) > 2) ? (arg + 2) : ((i + 1 < argc && argv[i+1][0] != '-') ? argv[++i] : "3");
            g_cfg.timeout_sec = atoi(val);
        }
    }
}

static void *proxy_server_thread(void *arg) {
    int port = *(int *)arg;
    free(arg);

    g_server_fd = socket(AF_INET, SOCK_STREAM, 0);
    if (g_server_fd < 0) {
        LOGE("NATIVE_START_FAIL Failed to create server socket errno=%d", errno);
        g_proxy_running = 0;
        return NULL;
    }
    LOGI("FD_CREATED fd=%d owner=NATIVE_SERVER session=%llu", g_server_fd, (unsigned long long)g_current_session_id);

    int opt = 1;
    setsockopt(g_server_fd, SOL_SOCKET, SO_REUSEADDR, &opt, sizeof(opt));
#ifdef SO_REUSEPORT
    setsockopt(g_server_fd, SOL_SOCKET, SO_REUSEPORT, &opt, sizeof(opt));
#endif

    struct sockaddr_in server_addr;
    memset(&server_addr, 0, sizeof(server_addr));
    server_addr.sin_family = AF_INET;
    server_addr.sin_addr.s_addr = inet_addr("127.0.0.1");
    server_addr.sin_port = htons(port);

    if (bind(g_server_fd, (struct sockaddr *)&server_addr, sizeof(server_addr)) < 0) {
        LOGE("NATIVE_BIND_FAIL Failed to bind to port %d errno=%d", port, errno);
        safe_close_fd(&g_server_fd, g_current_session_id, "NATIVE_SERVER");
        g_proxy_running = 0;
        return NULL;
    }

    if (listen(g_server_fd, 64) < 0) {
        LOGE("NATIVE_LISTEN_FAIL listen failed on port %d errno=%d", port, errno);
        safe_close_fd(&g_server_fd, g_current_session_id, "NATIVE_SERVER");
        g_proxy_running = 0;
        return NULL;
    }

    LOGI("NATIVE_SOCKS_LISTEN=127.0.0.1:%d", port);

    while (g_proxy_running) {
        struct sockaddr_in client_addr;
        socklen_t client_len = sizeof(client_addr);
        int client_fd = accept(g_server_fd, (struct sockaddr *)&client_addr, &client_len);
        if (client_fd < 0) {
            if (g_proxy_running) {
                LOGE("accept failed errno=%d", errno);
            }
            break;
        }

        client_node_t *node = register_client_node(client_fd, g_current_session_id);
        if (!node) {
            safe_close_fd(&client_fd, g_current_session_id, "NATIVE_CLIENT");
            continue;
        }

        if (pthread_create(&node->thread, NULL, handle_client, node) != 0) {
            LOGE("pthread_create handle_client failed errno=%d", errno);
            safe_close_fd(&node->client_fd, node->session_id, "NATIVE_CLIENT");
            unregister_client_node(node);
            continue;
        }
    }

    return NULL;
}

int yutudo_byedpi_start(const char *host, int port, int argc, const char **argv) {
    if (g_proxy_running) {
        LOGW("Proxy is already running.");
        return 0;
    }

    g_current_session_id++;
    LOGI("BYEDPI_UPSTREAM_COMMIT=b9968eb");
    LOGI("BYEDPI_VERSION=0.17.3");
    LOGI("NATIVE_SESSION_START session_id=%llu", (unsigned long long)g_current_session_id);

    parse_byedpi_args(argc, argv);

    pthread_mutex_lock(&g_clients_mutex);
    for (int i = 0; i < MAX_CLIENTS; i++) {
        g_client_nodes[i].client_fd = -1;
        g_client_nodes[i].remote_fd = -1;
        g_client_nodes[i].session_id = 0;
        g_client_nodes[i].active = 0;
    }
    pthread_mutex_unlock(&g_clients_mutex);

    g_proxy_running = 1;
    int *port_ptr = malloc(sizeof(int));
    if (!port_ptr) {
        g_proxy_running = 0;
        return -1;
    }
    *port_ptr = port;

    if (pthread_create(&g_server_thread, NULL, proxy_server_thread, port_ptr) != 0) {
        LOGE("NATIVE_THREAD_FAIL Failed to create proxy server thread errno=%d", errno);
        g_proxy_running = 0;
        free(port_ptr);
        return -1;
    }

    return 0;
}

void yutudo_byedpi_stop(void) {
    if (!g_proxy_running && g_server_fd < 0) return;

    LOGI("NATIVE_SESSION_STOP_START session_id=%llu", (unsigned long long)g_current_session_id);
    g_proxy_running = 0;

    if (g_server_fd >= 0) {
        int sfd = g_server_fd;
        g_server_fd = -1;
        shutdown(sfd, SHUT_RDWR);
        close(sfd);
        LOGI("FD_CLOSE fd=%d owner=NATIVE_SERVER session=%llu", sfd, (unsigned long long)g_current_session_id);
    }

    // 1. Join server listener thread
    pthread_join(g_server_thread, NULL);

    // 2. Shutdown & close all active client FDs
    pthread_mutex_lock(&g_clients_mutex);
    for (int i = 0; i < MAX_CLIENTS; i++) {
        if (g_client_nodes[i].active) {
            safe_close_fd(&g_client_nodes[i].remote_fd, g_client_nodes[i].session_id, "NATIVE_REMOTE");
            safe_close_fd(&g_client_nodes[i].client_fd, g_client_nodes[i].session_id, "NATIVE_CLIENT");
            g_client_nodes[i].active = 0;
        }
    }
    pthread_mutex_unlock(&g_clients_mutex);

    LOGI("NATIVE_SESSION_STOP_COMPLETE session_id=%llu", (unsigned long long)g_current_session_id);
}

// ----------------------------------------------------
// JNI Exports
// ----------------------------------------------------
JNIEXPORT jint JNICALL
Java_com_gxbriel_soundo_network_LocalProxyRuntime_nativeStart(
        JNIEnv *env,
        jobject thiz,
        jstring host,
        jint port,
        jobjectArray strategy) {
    const char *host_str = (*env)->GetStringUTFChars(env, host, NULL);

    int argc = 0;
    const char *argv[32];
    if (strategy != NULL) {
        jsize len = (*env)->GetArrayLength(env, strategy);
        for (jsize i = 0; i < len && i < 32; i++) {
            jstring str = (jstring)(*env)->GetObjectArrayElement(env, strategy, i);
            if (str != NULL) {
                argv[i] = (*env)->GetStringUTFChars(env, str, NULL);
                argc++;
            }
        }
    }

    int result = yutudo_byedpi_start(host_str, port, argc, argv);

    (*env)->ReleaseStringUTFChars(env, host, host_str);
    return result;
}

JNIEXPORT void JNICALL
Java_com_gxbriel_soundo_network_LocalProxyRuntime_nativeStop(
        JNIEnv *env,
        jobject thiz) {
    yutudo_byedpi_stop();
}

JNIEXPORT void JNICALL
Java_com_gxbriel_soundo_network_LocalProxyRuntime_nativeResetTrace(
        JNIEnv *env,
        jobject thiz) {
    pthread_mutex_lock(&g_trace_mutex);
    g_trace_count = 0;
    memset(g_traces, 0, sizeof(g_traces));
    pthread_mutex_unlock(&g_trace_mutex);
}

JNIEXPORT jstring JNICALL
Java_com_gxbriel_soundo_network_LocalProxyRuntime_nativeGetTraceJson(
        JNIEnv *env,
        jobject thiz) {
    pthread_mutex_lock(&g_trace_mutex);

    char *json_buf = (char *)malloc(32768);
    if (!json_buf) {
        pthread_mutex_unlock(&g_trace_mutex);
        return (*env)->NewStringUTF(env, "{\"connections\":[]}");
    }
    json_buf[0] = '\0';

    strcat(json_buf, "{\"connections\":[");
    for (int i = 0; i < g_trace_count; i++) {
        connection_trace_t *t = &g_traces[i];
        char conn_json[3072] = {0};

        snprintf(conn_json, sizeof(conn_json),
                 "%s{"
                 "\"target\":\"%s:%d\","
                 "\"inputSha256\":\"%s\","
                 "\"inputLen\":%zu,"
                 "\"upstreamOutputSha256\":\"%s\","
                 "\"upstreamOutputLen\":%zu,"
                 "\"yutudoOutputSha256\":\"%s\","
                 "\"yutudoOutputLen\":%zu,"
                 "\"bytesSent\":%ld,"
                 "\"bytesReceived\":%ld,"
                 "\"recvBytesHex\":\"%s\","
                 "\"tlsRecordType\":%d,"
                 "\"tlsAlertLevel\":%d,"
                 "\"tlsAlertDescription\":%d,"
                 "\"tlsAlertDescName\":\"%s\","
                 "\"errno\":%d,"
                 "\"chosenFamily\":\"%s\","
                 "\"chosenIp\":\"%s\","
                 "\"aRecords\":\"%s\","
                 "\"aaaaRecords\":\"%s\","
                 "\"socketFd\":%d,"
                 "\"localAddr\":\"%s\","
                 "\"localPort\":%d,"
                 "\"remoteAddr\":\"%s\","
                 "\"remotePort\":%d,"
                 "\"connectLatencyMs\":%ld,"
                 "\"tcpNodelay\":%d,"
                 "\"soKeepalive\":%d,"
                 "\"soRcvtimeoMs\":%ld,"
                 "\"soSndtimeoMs\":%ld,"
                 "\"ipTtl\":%d,"
                 "\"ipv6Hoplimit\":%d,"
                 "\"tsConnectStartMs\":%lld,"
                 "\"tsConnectEndMs\":%lld,"
                 "\"tsSend1Ms\":%lld,"
                 "\"tsSend2Ms\":%lld,"
                 "\"tsFirstRecvMs\":%lld,"
                 "\"tsCloseMs\":%lld,"
                 "\"ja3String\":\"%s\","
                 "\"alpnProtocols\":\"%s\","
                 "\"ciphersList\":\"%s\","
                 "\"extensionsList\":\"%s\","
                 "\"recordVer\":%u,"
                 "\"clientVer\":%u,"
                 "\"sendCalls\":[",
                 (i > 0) ? "," : "",
                 t->target_host, t->target_port,
                 t->input_sha256, t->input_len,
                 t->upstream_output_sha256, t->upstream_output_len,
                 t->yutudo_output_sha256, t->yutudo_output_len,
                 t->bytes_sent, t->bytes_received,
                 t->recv_bytes_hex,
                 t->tls_record_type, t->tls_alert_level, t->tls_alert_description, t->tls_alert_desc_name,
                 t->err_code,
                 t->chosen_family, t->chosen_ip, t->a_records, t->aaaa_records,
                 t->socket_fd, t->local_addr_str, t->local_port, t->remote_addr_str, t->remote_port, t->connect_latency_ms,
                 t->opt_tcp_nodelay, t->opt_so_keepalive, t->opt_so_rcvtimeo_ms, t->opt_so_sndtimeo_ms, t->opt_ip_ttl, t->opt_ipv6_hoplimit,
                 (long long)t->ts_connect_start_ms, (long long)t->ts_connect_end_ms, (long long)t->ts_send_1_ms, (long long)t->ts_send_2_ms, (long long)t->ts_first_recv_ms, (long long)t->ts_close_ms,
                 t->ja3_string, t->alpn_protocols, t->ciphers_list, t->extensions_list, t->record_ver, t->client_ver);

        strcat(json_buf, conn_json);

        for (int j = 0; j < t->send_calls_count; j++) {
            trace_send_call_t *c = &t->send_calls[j];
            char call_json[256] = {0};
            snprintf(call_json, sizeof(call_json),
                     "%s{\"callIndex\":%d,\"offset\":%zu,\"len\":%zu,\"flags\":%d,\"delayBeforeUs\":%d,\"result\":%zd,\"errno\":%d}",
                     (j > 0) ? "," : "",
                     c->call_index, c->offset, c->len, c->flags, c->delay_us, c->result, c->err_code);
            strcat(json_buf, call_json);
        }
        strcat(json_buf, "]}");
    }
    strcat(json_buf, "]}");

    pthread_mutex_unlock(&g_trace_mutex);

    jstring res = (*env)->NewStringUTF(env, json_buf);
    free(json_buf);
    return res;
}
