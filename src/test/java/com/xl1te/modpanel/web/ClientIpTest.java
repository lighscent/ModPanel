package com.xl1te.modpanel.web;

import com.xl1te.modpanel.testing.FakeHttpContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpTest {

    @Test
    void proxyModeTakesTheFirstForwardedAddressAndTrimsIt() {
        var ctx = FakeHttpContext.get("/")
                .remoteAddr("10.0.0.5")
                .requestHeader("X-Forwarded-For", " 203.0.113.9 , 10.1.1.1")
                .ctx();

        assertEquals("203.0.113.9", ClientIp.extract(ctx, true));
    }

    @Test
    void proxyModeFallsBackToRemoteAddressWithoutHeader() {
        var ctx = FakeHttpContext.get("/").remoteAddr("10.0.0.5").ctx();

        assertEquals("10.0.0.5", ClientIp.extract(ctx, true));
    }

    @Test
    void proxyModeFallsBackOnEmptyHeader() {
        var ctx = FakeHttpContext.get("/")
                .remoteAddr("10.0.0.5")
                .requestHeader("X-Forwarded-For", "")
                .ctx();

        assertEquals("10.0.0.5", ClientIp.extract(ctx, true));
    }

    @Test
    void forwardedHeaderIsIgnoredOutsideProxyMode() {
        var ctx = FakeHttpContext.get("/")
                .remoteAddr("10.0.0.5")
                .requestHeader("X-Forwarded-For", "203.0.113.9")
                .ctx();

        assertEquals("10.0.0.5", ClientIp.extract(ctx, false));
    }
}
