package vn.phucvuban.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.staff.Role;
import vn.phucvuban.staff.SessionActivity;

@Component
class ServiceEvents {
    enum Topic {
        FLOOR(Role.PHUC_VU, Role.LE_TAN, Role.QUAN_LY),
        KITCHEN(Role.BEP),
        CHECKOUT(Role.THU_NGAN, Role.QUAN_LY);

        final Set<Role> audience;
        Topic(Role... roles) { audience = Set.of(roles); }
    }

    record Change(Set<Topic> topics) { }
    private record Subscriber(Role role, HttpSession session, SseEmitter stream) { }
    private final Set<Subscriber> subscribers = ConcurrentHashMap.newKeySet();
    private final ApplicationEventPublisher publisher;
    private final SessionActivity activity;

    ServiceEvents(ApplicationEventPublisher publisher, SessionActivity activity) {
        this.publisher = publisher;
        this.activity = activity;
    }

    void changed(Topic... topics) { publisher.publishEvent(new Change(Set.of(topics))); }

    SseEmitter subscribe(Role role, HttpSession session) {
        var stream = new SseEmitter(0L);
        var subscriber = new Subscriber(role, session, stream);
        subscribers.add(subscriber);
        stream.onCompletion(() -> subscribers.remove(subscriber));
        stream.onTimeout(() -> close(subscriber));
        stream.onError(error -> subscribers.remove(subscriber));
        send(subscriber, SseEmitter.event().comment("connected").reconnectTime(1500));
        return stream;
    }

    @TransactionalEventListener
    void afterCommit(Change change) {
        for (Subscriber subscriber : subscribers) {
            if (change.topics().stream().anyMatch(topic -> topic.audience.contains(subscriber.role()))) {
                send(subscriber, SseEmitter.event().name("change").data("refresh"));
            }
        }
    }

    @Scheduled(fixedRate = 15_000)
    void heartbeat() {
        for (Subscriber subscriber : subscribers) send(subscriber, SseEmitter.event().comment("keep-alive"));
    }

    private void send(Subscriber subscriber, SseEmitter.SseEventBuilder event) {
        if (!activity.active(subscriber.session())) {
            close(subscriber);
            return;
        }
        try { subscriber.stream().send(event); }
        catch (IOException | IllegalStateException disconnected) { close(subscriber); }
    }

    private void close(Subscriber subscriber) {
        if (subscribers.remove(subscriber)) subscriber.stream().complete();
    }
}

@RestController
class EventsController {
    private final ServiceEvents events;

    EventsController(ServiceEvents events) { this.events = events; }

    @GetMapping(value = "/api/v1/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> subscribe(@AuthenticationPrincipal Employee actor, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Accel-Buffering", "no")
            .body(events.subscribe(actor.role(), request.getSession(false)));
    }
}
