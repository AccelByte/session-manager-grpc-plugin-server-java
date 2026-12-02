// Copyright (c) 2026 AccelByte Inc. All Rights Reserved.
// This is licensed software from AccelByte Inc, for limitations
// and restrictions contact your company contract manager.

package net.accelbyte.session.sessionmanager.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.protobuf.Empty;
import com.google.protobuf.Struct;
import com.google.protobuf.Value;
import io.grpc.stub.StreamObserver;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.testing.junit5.OpenTelemetryExtension;
import io.opentelemetry.sdk.trace.data.SpanData;
import net.accelbyte.sdk.core.AccelByteSDK;
import net.accelbyte.session.manager.BaseSession;
import net.accelbyte.session.manager.GameSession;
import net.accelbyte.session.manager.SessionCreatedRequest;
import net.accelbyte.session.manager.SessionDeletedRequest;
import net.accelbyte.session.manager.SessionResponse;
import net.accelbyte.session.manager.User;
import net.accelbyte.session.sessionmanager.observability.Obs;
import net.accelbyte.session.sessionmanager.observability.Telemetry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

/**
 * Each callback records the session's namespace, ID and member count on the span and logs one
 * line with them, and never the session's secret, members or attributes.
 */
public class SessionManagerTests {

    @RegisterExtension
    static final OpenTelemetryExtension otel = OpenTelemetryExtension.create();

    private static final GameSession GAME_SESSION = GameSession.newBuilder()
            .setSecret("session-secret")
            .setSession(BaseSession.newBuilder()
                    .setId("session-1")
                    .setNamespace("mygame")
                    .setAttributes(Struct.newBuilder()
                            .putFields("map", Value.newBuilder().setStringValue("desert").build()))
                    .addMembers(User.newBuilder().setId("user-1"))
                    .addMembers(User.newBuilder().setId("user-2")))
            .build();

    private final Logger log = (Logger) LoggerFactory.getLogger(SessionManagerImplementation.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final SessionManagerImplementation service =
            new SessionManagerImplementation(mock(AccelByteSDK.class));

    @BeforeEach
    void captureLogs() {
        logs.start();
        log.addAppender(logs);
    }

    @AfterEach
    void stopCapturing() {
        log.detachAppender(logs);
    }

    @Test
    @SuppressWarnings("unchecked")
    void sessionCreatedAddsTheSampleAttributeAndKeepsTheOthers() {
        StreamObserver<SessionResponse> observer = mock(StreamObserver.class);

        inSpan(() -> service.onSessionCreated(
                SessionCreatedRequest.newBuilder().setSession(GAME_SESSION).build(), observer));

        ArgumentCaptor<SessionResponse> response = ArgumentCaptor.forClass(SessionResponse.class);
        verify(observer).onNext(response.capture());
        verify(observer, never()).onError(any());
        Struct attributes = response.getValue().getSession().getSession().getAttributes();
        assertEquals("value from GRPC server", attributes.getFieldsOrThrow("SAMPLE").getStringValue());
        assertEquals("desert", attributes.getFieldsOrThrow("map").getStringValue());
        assertRecorded("game session created");
    }

    @Test
    @SuppressWarnings("unchecked")
    void sessionDeletedRecordsTheSession() {
        inSpan(() -> service.onSessionDeleted(
                SessionDeletedRequest.newBuilder().setSession(GAME_SESSION).build(), mock(StreamObserver.class)));

        assertRecorded("game session deleted");
    }

    /** The agent's SERVER span stands in for the span the attributes are added to. */
    private static void inSpan(Runnable call) {
        Span span = Obs.startSpan("SessionManager/Call");
        try (Scope scope = span.makeCurrent()) {
            call.run();
        } finally {
            span.end();
        }
    }

    private void assertRecorded(String message) {
        SpanData span = otel.getSpans().get(0);
        assertEquals("mygame", span.getAttributes().get(Telemetry.AGS_NAMESPACE));
        assertEquals("session-1", span.getAttributes().get(Telemetry.AGS_SESSION_ID));
        assertEquals(2L, span.getAttributes().get(Telemetry.EXTEND_SESSION_MEMBER_COUNT));

        assertEquals(1, logs.list.size());
        ILoggingEvent line = logs.list.get(0);
        assertEquals(message, line.getFormattedMessage());
        assertEquals("session-1", line.getMDCPropertyMap().get("ags.session.id"));
        assertEquals("mygame", line.getMDCPropertyMap().get("ags.namespace"));
        assertEquals("2", line.getMDCPropertyMap().get("extend.session.member_count"));
        String logged = line.getFormattedMessage() + line.getMDCPropertyMap();
        for (String secret : new String[] {"session-secret", "user-1", "desert"}) {
            assertFalse(logged.contains(secret), "logged " + secret);
        }
    }
}
