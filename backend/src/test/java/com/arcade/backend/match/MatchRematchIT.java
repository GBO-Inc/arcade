package com.arcade.backend.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.arcade.backend.AbstractIntegrationTest;
import com.arcade.backend.auth.User;
import com.arcade.backend.auth.UserRepository;
import com.arcade.backend.engine.dummy.DummyMove;
import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Type;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "arcade.match.rematch-timeout=200ms")
class MatchRematchIT extends AbstractIntegrationTest {

  private static final String ALLOWED_ORIGIN = "http://localhost:5173";

  @LocalServerPort private int port;

  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private MatchService matchService;
  @Autowired private FinishedMatchStore finishedMatchStore;
  @Autowired private UserRepository userRepository;

  private WebSocketStompClient stompClient;
  private String wsUrl;

  @BeforeEach
  void setUp() {
    stompClient = new WebSocketStompClient(new StandardWebSocketClient());
    stompClient.setMessageConverter(new MappingJackson2MessageConverter());
    wsUrl = "ws://localhost:" + port + "/ws";
  }

  @Test
  void acceptDeclineTimeoutAndDisconnectFlows() throws Exception {
    acceptFlow();
    declineFlow();
    timeoutFlow();
    disconnectFlow();
  }

  @Test
  void runningMatchRequestIsRejectedAndUnknownIsNotFound() throws Exception {
    String first = newUserId();
    String second = newUserId();
    Match<?, ?> running =
        matchService.createFromFullRoom(301L, GameType.CONNECT_FOUR, List.of(first, second));

    StompSession session = connectAs(first);
    BlockingQueue<MatchErrorMessage> errors = new LinkedBlockingQueue<>();
    session.subscribe("/user/queue/errors", handler(MatchErrorMessage.class, errors));
    Thread.sleep(150);

    session.send("/app/match/" + running.getId() + "/rematch/request", "");

    MatchErrorMessage error = errors.poll(5, TimeUnit.SECONDS);
    assertThat(error).isNotNull();
    assertThat(error.code()).isEqualTo("MATCH_STILL_RUNNING");
    session.disconnect();
  }

  private void acceptFlow() throws Exception {
    String first = newUserId();
    String second = newUserId();
    Match<?, ?> finished = finish(first, second);
    StompSession requester = connectAs(first);
    StompSession opponent = connectAs(second);
    BlockingQueue<JsonNode> opponentEvents = new LinkedBlockingQueue<>();
    BlockingQueue<JsonNode> requesterStarted = new LinkedBlockingQueue<>();
    opponent.subscribe("/user/queue/rematch", handler(JsonNode.class, opponentEvents));
    requester.subscribe("/user/queue/rematch", handler(JsonNode.class, requesterStarted));
    Thread.sleep(150);

    requester.send("/app/match/" + finished.getId() + "/rematch/request", "");
    JsonNode requestEvent = opponentEvents.poll(5, TimeUnit.SECONDS);
    assertThat(requestEvent).isNotNull();
    assertThat(requestEvent.get("type").asText()).isEqualTo("REMATCH_REQUESTED");

    opponent.send("/app/match/" + finished.getId() + "/rematch/accept", "");
    JsonNode fromRequester = requesterStarted.poll(5, TimeUnit.SECONDS);
    JsonNode fromOpponent = opponentEvents.poll(5, TimeUnit.SECONDS);
    assertThat(fromRequester).isNotNull();
    assertThat(fromOpponent).isNotNull();
    assertThat(fromRequester.get("type").asText()).isEqualTo("REMATCH_STARTED");
    assertThat(fromRequester.get("newMatchId").asText())
        .isEqualTo(fromOpponent.get("newMatchId").asText());
    assertThat(fromRequester.get("oldMatchId").asText()).isEqualTo(finished.getId().toString());

    Match<?, ?> newMatch =
        matchService.getLiveMatchForRematch(
            UUID.fromString(fromRequester.get("newMatchId").asText()));
    assertThat(newMatch.getGameType()).isEqualTo(GameType.CONNECT_FOUR);
    assertThat(newMatch.getPlayers())
        .containsExactly(finished.getPlayers().get(1), finished.getPlayers().get(0));
    assertThat(newMatch.getCurrentTurnPlayerId()).isEqualTo(finished.getPlayers().get(1));

    requester.disconnect();
    opponent.disconnect();
  }

  private void declineFlow() throws Exception {
    String first = newUserId();
    String second = newUserId();
    Match<?, ?> finished = finish(first, second);
    StompSession requester = connectAs(first);
    StompSession opponent = connectAs(second);
    BlockingQueue<JsonNode> requested = new LinkedBlockingQueue<>();
    BlockingQueue<JsonNode> declined = new LinkedBlockingQueue<>();
    opponent.subscribe("/user/queue/rematch", handler(JsonNode.class, requested));
    requester.subscribe("/user/queue/rematch", handler(JsonNode.class, declined));
    Thread.sleep(150);

    requester.send("/app/match/" + finished.getId() + "/rematch/request", "");
    assertThat(requested.poll(5, TimeUnit.SECONDS)).isNotNull();
    opponent.send("/app/match/" + finished.getId() + "/rematch/decline", "");

    JsonNode event = declined.poll(5, TimeUnit.SECONDS);
    assertThat(event).isNotNull();
    assertThat(event.get("reason").asText()).isEqualTo("DECLINED");

    requester.disconnect();
    opponent.disconnect();
  }

  private void timeoutFlow() throws Exception {
    String first = newUserId();
    String second = newUserId();
    Match<?, ?> finished = finish(first, second);
    StompSession requester = connectAs(first);
    StompSession opponent = connectAs(second);
    BlockingQueue<JsonNode> requested = new LinkedBlockingQueue<>();
    BlockingQueue<JsonNode> timedOut = new LinkedBlockingQueue<>();
    opponent.subscribe("/user/queue/rematch", handler(JsonNode.class, requested));
    requester.subscribe("/user/queue/rematch", handler(JsonNode.class, timedOut));
    Thread.sleep(150);

    requester.send("/app/match/" + finished.getId() + "/rematch/request", "");
    assertThat(requested.poll(5, TimeUnit.SECONDS)).isNotNull();

    JsonNode event = timedOut.poll(5, TimeUnit.SECONDS);
    assertThat(event).isNotNull();
    assertThat(event.get("reason").asText()).isEqualTo("NO_RESPONSE");

    requester.disconnect();
    opponent.disconnect();
  }

  private void disconnectFlow() throws Exception {
    String first = newUserId();
    String second = newUserId();
    Match<?, ?> finished = finish(first, second);
    StompSession requester = connectAs(first);
    StompSession opponent = connectAs(second);
    BlockingQueue<JsonNode> requested = new LinkedBlockingQueue<>();
    BlockingQueue<JsonNode> cancelled = new LinkedBlockingQueue<>();
    opponent.subscribe("/user/queue/rematch", handler(JsonNode.class, requested));
    requester.subscribe("/user/queue/rematch", handler(JsonNode.class, cancelled));
    Thread.sleep(150);

    requester.send("/app/match/" + finished.getId() + "/rematch/request", "");
    assertThat(requested.poll(5, TimeUnit.SECONDS)).isNotNull();
    opponent.disconnect();

    JsonNode event = cancelled.poll(5, TimeUnit.SECONDS);
    assertThat(event).isNotNull();
    assertThat(event.get("reason").asText()).isEqualTo("LEFT");
    requester.disconnect();
  }

  private Match<?, ?> finish(String first, String second) {
    Match<?, ?> match =
        matchService.createFromFullRoom(302L, GameType.CONNECT_FOUR, List.of(first, second));
    matchService.connectPlayer(match.getId(), first);
    matchService.connectPlayer(match.getId(), second);
    for (int i = 0; i < 5; i++) {
      String player = i % 2 == 0 ? match.getPlayers().get(0) : match.getPlayers().get(1);
      matchService.submitMove(match.getId(), player, new DummyMove(player));
    }
    assertThat(finishedMatchStore.findById(match.getId())).isPresent();
    return match;
  }

  private String newUserId() {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    String name = "r" + suffix;
    User user =
        userRepository.save(new User(name, name + "@example.com", "x", name, Instant.now()));
    return String.valueOf(user.getId());
  }

  private String validToken(String subject) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .subject(subject)
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }

  private StompSession connectAs(String subject) throws Exception {
    StompHeaders connectHeaders = new StompHeaders();
    connectHeaders.add("Authorization", "Bearer " + validToken(subject));
    WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
    handshakeHeaders.setOrigin(ALLOWED_ORIGIN);
    return stompClient
        .connectAsync(wsUrl, handshakeHeaders, connectHeaders, new StompSessionHandlerAdapter() {})
        .get(5, TimeUnit.SECONDS);
  }

  private <T> StompFrameHandler handler(Class<T> type, BlockingQueue<T> queue) {
    return new StompFrameHandler() {
      @Override
      public Type getPayloadType(StompHeaders headers) {
        return type;
      }

      @Override
      public void handleFrame(StompHeaders headers, Object payload) {
        queue.offer(type.cast(payload));
      }
    };
  }
}
