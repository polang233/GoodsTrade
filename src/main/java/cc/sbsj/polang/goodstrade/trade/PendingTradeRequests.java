package cc.sbsj.polang.goodstrade.trade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 按发起者和接收者索引同一份请求。由服务端主线程访问。 */
final class PendingTradeRequests {
    private final Map<UUID, Map<UUID, TradeRequest>> incoming = new HashMap<>();
    private final Map<UUID, Map<UUID, TradeRequest>> outgoing = new HashMap<>();

    void add(TradeRequest request) {
        UUID sender = request.getSenderId();
        UUID target = request.getTargetId();
        incoming.computeIfAbsent(target, ignored -> new HashMap<>()).put(sender, request);
        outgoing.computeIfAbsent(sender, ignored -> new HashMap<>()).put(target, request);
    }

    List<TradeRequest> receivedBy(UUID target) {
        Map<UUID, TradeRequest> requests = incoming.get(target);
        if (requests == null) return Collections.emptyList();
        List<TradeRequest> active = new ArrayList<>();
        for (TradeRequest request : requests.values()) {
            if (!request.isExpired()) active.add(request);
        }
        return active;
    }

    boolean contains(UUID sender, UUID target) {
        Map<UUID, TradeRequest> requests = incoming.get(target);
        TradeRequest request = requests == null ? null : requests.get(sender);
        return request != null && !request.isExpired();
    }

    void removeAll(UUID player) {
        Map<UUID, TradeRequest> received = incoming.remove(player);
        if (received != null) {
            for (UUID sender : received.keySet()) remove(outgoing, sender, player);
        }
        Map<UUID, TradeRequest> sent = outgoing.remove(player);
        if (sent != null) {
            for (UUID target : sent.keySet()) remove(incoming, target, player);
        }
    }

    void removeExpired() {
        Iterator<Map<UUID, TradeRequest>> targets = incoming.values().iterator();
        while (targets.hasNext()) {
            Map<UUID, TradeRequest> requests = targets.next();
            requests.values().removeIf(request -> {
                if (!request.isExpired()) return false;
                remove(outgoing, request.getSenderId(), request.getTargetId());
                return true;
            });
            if (requests.isEmpty()) targets.remove();
        }
    }

    void clear() {
        incoming.clear();
        outgoing.clear();
    }

    private static void remove(Map<UUID, Map<UUID, TradeRequest>> index, UUID owner, UUID other) {
        Map<UUID, TradeRequest> requests = index.get(owner);
        if (requests == null) return;
        requests.remove(other);
        if (requests.isEmpty()) index.remove(owner);
    }
}
