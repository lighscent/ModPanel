package com.xl1te.modpanel.testing;

import com.xl1te.modpanel.utils.GsonProvider;
import io.javalin.http.Context;
import jakarta.servlet.http.HttpServletRequest;

import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Contexte Javalin simulé : enregistre ce que le handler écrit (statut, corps,
 * en-têtes) sans démarrer Jetty. Le JSON est parsé par le Gson de production,
 * donc les handlers voient les vrais types (Boolean, Integer...).
 */
public final class FakeHttpContext {

    private final Context ctx;
    private final Map<String, Object> attributes = new HashMap<>();
    private final Map<String, String> requestHeaders = new HashMap<>();
    private final Map<String, String> responseHeaders = new HashMap<>();
    private final Map<String, String> cookies = new HashMap<>();
    private final Map<String, String> queryParams = new HashMap<>();
    private final Map<String, String> pathParams = new HashMap<>();
    private String remoteAddr = "127.0.0.1";
    private String requestBody = "";
    private String responseBody = "";
    private int status = 200;

    public static FakeHttpContext get(String path) {
        return new FakeHttpContext(path);
    }

    public static FakeHttpContext post(String path) {
        return new FakeHttpContext(path);
    }

    private FakeHttpContext(String path) {
        this.ctx = mock(Context.class);

        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRemoteAddr()).thenAnswer(invocation -> remoteAddr);
        when(ctx.req()).thenReturn(req);
        when(ctx.path()).thenReturn(path);

        when(ctx.status(anyInt())).thenAnswer(invocation -> {
            status = invocation.getArgument(0);
            return ctx;
        });
        when(ctx.result()).thenAnswer(invocation -> responseBody);
        when(ctx.result(anyString())).thenAnswer(invocation -> {
            responseBody = invocation.getArgument(0);
            return ctx;
        });
        when(ctx.contentType(anyString())).thenReturn(ctx);

        when(ctx.header(anyString())).thenAnswer(invocation -> requestHeaders.get(invocation.getArgument(0)));
        when(ctx.header(anyString(), anyString())).thenAnswer(invocation -> {
            responseHeaders.put(invocation.getArgument(0), invocation.getArgument(1));
            return ctx;
        });
        when(ctx.cookie(anyString())).thenAnswer(invocation -> cookies.get(invocation.getArgument(0)));
        when(ctx.queryParam(anyString())).thenAnswer(invocation -> queryParams.get(invocation.getArgument(0)));
        when(ctx.pathParam(anyString())).thenAnswer(invocation -> pathParams.get(invocation.getArgument(0)));

        when(ctx.attribute(anyString())).thenAnswer(invocation -> attributes.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            attributes.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(ctx).attribute(anyString(), any());

        doAnswer(invocation -> GsonProvider.get().fromJson(requestBody, (Type) invocation.getArgument(0)))
                .when(ctx).bodyAsClass(any(Type.class));
    }

    public FakeHttpContext body(String json) {
        this.requestBody = json;
        return this;
    }

    public FakeHttpContext cookie(String name, String value) {
        cookies.put(name, value);
        return this;
    }

    /** En-tête de requête (Authorization, X-Forwarded-For...). */
    public FakeHttpContext requestHeader(String name, String value) {
        requestHeaders.put(name, value);
        return this;
    }

    public FakeHttpContext query(String name, String value) {
        queryParams.put(name, value);
        return this;
    }

    public FakeHttpContext pathParam(String name, String value) {
        pathParams.put(name, value);
        return this;
    }

    public FakeHttpContext remoteAddr(String value) {
        this.remoteAddr = value;
        return this;
    }

    public Context ctx() {
        return ctx;
    }

    public int status() {
        return status;
    }

    public String body() {
        return responseBody;
    }

    public String responseHeader(String name) {
        return responseHeaders.get(name);
    }

    public Object attribute(String name) {
        return attributes.get(name);
    }
}
