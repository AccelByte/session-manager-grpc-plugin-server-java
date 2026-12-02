// Copyright (c) 2025 AccelByte Inc. All Rights Reserved.
// This is licensed software from AccelByte Inc, for limitations
// and restrictions contact your company contract manager.

package net.accelbyte.session.sessionmanager.service;

import io.grpc.stub.StreamObserver;
import com.google.protobuf.Empty;
import com.google.protobuf.Value;
import io.opentelemetry.api.trace.Span;

import lombok.extern.slf4j.Slf4j;
import org.lognet.springboot.grpc.GRpcService;

import net.accelbyte.sdk.core.AccelByteSDK;
import net.accelbyte.session.manager.*;
import net.accelbyte.session.sessionmanager.observability.Obs;
import net.accelbyte.session.sessionmanager.observability.Telemetry;
import org.slf4j.MDC;

import org.springframework.beans.factory.annotation.Autowired;

@Slf4j
@GRpcService
public class SessionManagerImplementation extends SessionManagerGrpc.SessionManagerImplBase {

    private AccelByteSDK sdk;

    @Autowired
    public SessionManagerImplementation(AccelByteSDK sdk) {
        this.sdk = sdk;

        this.sdk.loginClient();

        log.info("SessionManager service initialized");
    }

    @Override
    public void onSessionCreated(SessionCreatedRequest request,
        StreamObserver<SessionResponse> responseObserver) {

        logSession("game session created", request.getSession().getSession());

        // Protobuf messages are immutable: add the attribute through a builder.
        GameSession.Builder gameSession = request.getSession().toBuilder();
        gameSession.getSessionBuilder().getAttributesBuilder()
            .putFields("SAMPLE", Value.newBuilder().setStringValue("value from GRPC server").build());

        SessionResponse response = SessionResponse.newBuilder()
            .setSession(gameSession)
            .build();

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    @Override
    public void onSessionUpdated(SessionUpdatedRequest request,
        StreamObserver<Empty> responseObserver) {

        logSession("game session updated", request.getSessionNew().getSession());

        responseObserver.onNext(Empty.newBuilder().build());
        responseObserver.onCompleted();
    }

    @Override
    public void onSessionDeleted(SessionDeletedRequest request,
        StreamObserver<Empty> responseObserver) {

        logSession("game session deleted", request.getSession().getSession());

        responseObserver.onNext(Empty.newBuilder().build());
        responseObserver.onCompleted();
    }

    @Override
    public void onPartyCreated(PartyCreatedRequest request,
        StreamObserver<PartyResponse> responseObserver) {

        logSession("party session created", request.getSession().getSession());

        // Protobuf messages are immutable: add the attribute through a builder.
        PartySession.Builder partySession = request.getSession().toBuilder();
        partySession.getSessionBuilder().getAttributesBuilder()
            .putFields("PARTY_SAMPLE", Value.newBuilder().setStringValue("party value from GRPC server").build());

        PartyResponse response = PartyResponse.newBuilder()
            .setSession(partySession)
            .build();

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    @Override
    public void onPartyUpdated(PartyUpdatedRequest request,
        StreamObserver<Empty> responseObserver) {

        logSession("party session updated", request.getSessionNew().getSession());

        responseObserver.onNext(Empty.newBuilder().build());
        responseObserver.onCompleted();
    }

    @Override
    public void onPartyDeleted(PartyDeletedRequest request,
        StreamObserver<Empty> responseObserver) {

        logSession("party session deleted", request.getSession().getSession());

        responseObserver.onNext(Empty.newBuilder().build());
        responseObserver.onCompleted();
    }

    /**
     * Puts the session's namespace, ID and member count on the current span and logs one line with
     * them. Nothing else from the session is recorded: it also holds the game session secret, the
     * members' user IDs and free-form attributes.
     */
    private static void logSession(String msg, BaseSession session) {
        Span span = Obs.currentSpan();
        span.setAttribute(Telemetry.AGS_NAMESPACE, session.getNamespace());
        span.setAttribute(Telemetry.AGS_SESSION_ID, session.getId());
        span.setAttribute(Telemetry.EXTEND_SESSION_MEMBER_COUNT, (long) session.getMembersCount());

        try (MDC.MDCCloseable namespace = MDC.putCloseable(Telemetry.AGS_NAMESPACE.getKey(), session.getNamespace());
                MDC.MDCCloseable sessionId = MDC.putCloseable(Telemetry.AGS_SESSION_ID.getKey(), session.getId());
                MDC.MDCCloseable memberCount = MDC.putCloseable(
                        Telemetry.EXTEND_SESSION_MEMBER_COUNT.getKey(), String.valueOf(session.getMembersCount()))) {
            log.info(msg);
        }
    }
}