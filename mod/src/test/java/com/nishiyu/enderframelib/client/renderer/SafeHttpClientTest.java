package com.nishiyu.enderframelib.client.renderer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * MOD の設定（{@link WebMediaManager} の私設網の遮断・許可ドメイン）が、MOD の {@link SafeHttpClient} の方針へ届くこと。
 * 転送そのもの（リダイレクト・chunked・上限・信頼するホスト・アドレスの分類）は :core の {@code core.net.SafeHttpClientTest} が見る。
 */
public class SafeHttpClientTest {

    private HttpServer server;
    private String baseUrl;
    private boolean savedAllow;
    private boolean savedBlock;

    @BeforeEach
    void setUp() throws IOException {
        savedAllow = WebMediaManager.allowExternalMedia;
        savedBlock = WebMediaManager.blockPrivateNetworkAccess;
        WebMediaManager.allowExternalMedia = true;
        WebMediaManager.blockPrivateNetworkAccess = false;
        WebMediaManager.ALLOWED_DOMAINS.clear();
        WebMediaManager.CONFIG_ALLOWED_DOMAINS = Set.of();

        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/final", exchange -> respond(exchange, 200, "hello".getBytes(StandardCharsets.UTF_8)));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
        WebMediaManager.allowExternalMedia = savedAllow;
        WebMediaManager.blockPrivateNetworkAccess = savedBlock;
        WebMediaManager.ALLOWED_DOMAINS.clear();
        WebMediaManager.CONFIG_ALLOWED_DOMAINS = Set.of();
    }

    @Test
    @DisplayName("私設網遮断が有効ならループバック URL は事前検査でも取得でも拒否する")
    void blocksLoopbackWhenPrivateNetworkAccessIsEnabled() {
        WebMediaManager.blockPrivateNetworkAccess = true;
        assertFalse(WebMediaManager.isUrlSafe(baseUrl + "/final"));
        assertThrows(IOException.class, () -> SafeHttpClient.fetchBytes(baseUrl + "/final", 1024));
    }

    @Test
    @DisplayName("許可ドメインを設定すると、それ以外のホストは取得前に拒否する")
    void enforcesDomainAllowlist() {
        WebMediaManager.CONFIG_ALLOWED_DOMAINS = Set.of("example.com");
        assertFalse(WebMediaManager.isUrlSafe(baseUrl + "/final"));
    }

    private static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
