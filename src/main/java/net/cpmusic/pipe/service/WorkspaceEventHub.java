package net.cpmusic.pipe.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class WorkspaceEventHub {

    private static final Duration EMITTER_TIMEOUT = Duration.ofMinutes(30);

    /** [from, to) */
    public record Sub(Long wsId, long from, long to, SseEmitter emitter) {

        boolean contains(long id) {
            return id >= from && id < to;
        }

        // подписчики различаются по идентичности, а не по значению полей
        @Override
        public boolean equals(Object o) {
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    private final Map<Long, Set<Sub>> subs = new ConcurrentHashMap<>();

    Sub register(Long wsId, long from, long to) {
        var sub = new Sub(wsId, from, to, new SseEmitter(EMITTER_TIMEOUT.toMillis()));

        subs.compute(wsId, (_, set) -> {
            var result = set != null ? set : ConcurrentHashMap.<Sub>newKeySet();
            result.add(sub);
            return result;
        });

        Runnable cleanup = () -> remove(sub);
        sub.emitter().onCompletion(cleanup);
        sub.emitter().onTimeout(cleanup);
        sub.emitter().onError(_ -> cleanup.run());
        return sub;
    }

    void send(Sub sub, EventType type, @NonNull Object data) {
        trySend(sub, SseEmitter.event()
                .name(type.getName())
                .data(data)
        );
    }

    void send(Sub sub, EventType type) {
        trySend(sub, SseEmitter.event()
                .name(type.getName())
                .data("{}")
        );
    }

    void publish(Long wsId, Long pos, EventType type, Object dto) {
        subs.getOrDefault(wsId, Set.of()).stream()
                .filter(s -> s.contains(pos))
                .forEach(s -> send(s, type, dto));
    }

    void complete(Sub sub, EventType type) {
        send(sub, type);
        remove(sub);
        sub.emitter().complete();
    }

    void completeAll(Long wsId, EventType type) {
        new ArrayList<>(subs.getOrDefault(wsId, Set.of()))
                .forEach(s -> complete(s, type));
    }

    @Scheduled(fixedRate = 20_000)
    void heartbeat() {
        subs.values().forEach(set ->
                set.forEach(s -> trySend(s, SseEmitter.event().comment("ping"))));
    }

    private void trySend(Sub sub, SseEmitter.SseEventBuilder event) {
        try {
            sub.emitter().send(event);
        } catch (Exception e) {
            log.debug("SSE send failed, dropping subscriber of workspace {}", sub.wsId(), e);
            remove(sub);
            sub.emitter().completeWithError(e);
        }
    }

    private void remove(Sub sub) {
        subs.computeIfPresent(sub.wsId(), (_, set) -> {
            set.remove(sub);
            return set.isEmpty() ? null : set;
        });
    }

    @Getter
    @RequiredArgsConstructor
    public enum EventType {
        PAGE_DONE("page-done"),
        CLOSED("closed"),
        ITEM_READY("item-ready"),
        LINK_READY("link-ready"),
        ITEM_DELETE("item_delete");

        private final String name;
    }
}
