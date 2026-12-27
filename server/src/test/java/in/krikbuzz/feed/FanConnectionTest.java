package in.krikbuzz.feed;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import in.krikbuzz.match.CricketEngine;
import in.krikbuzz.match.MatchSnapshot;
import in.krikbuzz.match.MatchStore;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FanConnectionTest {
    @Test
    void overlapDuplicateAndSideMessagesNeverAdvanceTheBallCursor() throws Exception {
        var socket = mock(WebSocketSession.class);
        when(socket.getAcceptedProtocol()).thenReturn(FanConnection.SCORE_PROTOCOL);
        var fan = new FanConnection(socket, 52);
        var store = mock(MatchStore.class);
        when(store.snapshot("demo")).thenReturn(new MatchSnapshot("demo", true, 52,
                CricketEngine.demo(), 1, CricketEngine.demo().current().score(), null, null, null, null));
        var stale = new TextMessage("overlap");
        var next = new TextMessage("next");
        var side = new TextMessage("side");
        var last = new TextMessage("last");
        fan.offer(new FanConnection.Frame(52, stale, null));
        fan.offer(new FanConnection.Frame(53, next, null));
        fan.offer(new FanConnection.Frame(0, side, null));
        fan.offer(new FanConnection.Frame(53, next, null));
        fan.offer(new FanConnection.Frame(54, last, null));
        doAnswer(call -> {
            fan.stop(CloseStatus.NORMAL);
            return null;
        }).when(socket).sendMessage(last);
        fan.write("demo", store, new JsonMapper());
        verify(socket, never()).sendMessage(stale);
        verify(socket, times(1)).sendMessage(next);
        var order = inOrder(socket);
        order.verify(socket).sendMessage(next);
        order.verify(socket).sendMessage(side);
        order.verify(socket).sendMessage(last);
    }

    @Test
    void fullBufferClosesOnlyThatSubscriberWithoutBlockingProducer() throws Exception {
        var socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        var fan = new FanConnection(socket, 0);
        var closing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            closing.countDown();
            release.await(3, TimeUnit.SECONDS);
            return null;
        }).when(socket).close(any(CloseStatus.class));
        try {
            for (int i = 1; i <= 130; i++) fan.offer(new FanConnection.Frame(i, new TextMessage("ball"), null));
            assertThat(closing.await(1, TimeUnit.SECONDS)).isTrue();
            verify(socket).close(CloseStatus.SESSION_NOT_RELIABLE);
        } finally {
            release.countDown();
        }
    }

    @Test
    void plainClientUsesCursorWithoutReadingFullScorecardSnapshot() throws Exception {
        var socket = mock(WebSocketSession.class);
        when(socket.getAcceptedProtocol()).thenReturn(null);
        var fan = new FanConnection(socket, 10);
        var store = mock(MatchStore.class);
        when(store.cursor("demo")).thenReturn(10L);
        var next = new TextMessage("next");
        fan.offer(new FanConnection.Frame(11, next, null));
        doAnswer(call -> {
            fan.stop(CloseStatus.NORMAL);
            return null;
        }).when(socket).sendMessage(next);
        fan.write("demo", store, new JsonMapper());
        verify(store).cursor("demo");
        verify(store, never()).snapshot(any());
        verify(socket).sendMessage(next);
    }
}
