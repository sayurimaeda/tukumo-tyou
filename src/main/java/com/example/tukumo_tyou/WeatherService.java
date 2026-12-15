package com.example.tukumo_tyou;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!portfolio")
class WeatherService {
    static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private final OpenMeteo provider;
    private final Cache<ForecastKey, OpenMeteo.Forecast> forecasts = new Cache<>(Duration.ofMinutes(30));
    private final Cache<String, List<SharedPreferences.Site>> locations = new Cache<>(Duration.ofHours(24));

    WeatherService(OpenMeteo provider) { this.provider = provider; }

    private record ForecastKey(double latitude, double longitude, LocalDate today) {}

    OpenMeteo.Forecast forecast(SharedPreferences.Site site) {
        LocalDate today = LocalDate.now(TOKYO);
        var key = new ForecastKey(OpenMeteo.rounded(site.latitude()), OpenMeteo.rounded(site.longitude()), today);
        return forecasts.get(key, () -> provider.forecast(key.latitude(), key.longitude(), today));
    }

    List<SharedPreferences.Site> search(String keyword) {
        return locations.get(keyword, () -> provider.search(keyword));
    }

    // Site forms store the display label. The geocoder expects the locality without the prefecture.
    List<SharedPreferences.Site> resolveRegion(String label) {
        String query = label.replaceFirst("^[^ ]+[都道府県] +", "")
                .replaceFirst("（[0-9.]+, [0-9.]+）$", "");
        return search(query).stream().filter(place -> label.equals(place.name())).toList();
    }

    // Keep one request in flight per key, including when two accounts choose the same region.
    private static final class Cache<K, V> {
        private static final int CAPACITY = 256;
        private record Entry<V>(CompletableFuture<V> value, Instant expires) {}
        private final LinkedHashMap<K, Entry<V>> values = new LinkedHashMap<>(16, .75f, true);
        private final Duration duration;

        Cache(Duration duration) { this.duration = duration; }

        V get(K key, Supplier<V> load) {
            CompletableFuture<V> promise;
            boolean owner;
            synchronized (values) {
                var prior = values.get(key);
                owner = prior == null || prior.expires().isBefore(Instant.now());
                if (owner) {
                    if (values.size() >= CAPACITY && prior == null) {
                        var oldest = values.entrySet().stream().filter(entry -> !entry.getValue().expires().equals(Instant.MAX))
                                .findFirst().orElseThrow(() -> new IllegalStateException("Weather requests busy"));
                        values.remove(oldest.getKey());
                    }
                    promise = new CompletableFuture<>();
                    values.put(key, new Entry<>(promise, Instant.MAX));
                } else {
                    promise = prior.value();
                }
            }
            if (owner) {
                Duration expiry = duration;
                try {
                    promise.complete(load.get());
                } catch (RuntimeException e) {
                    expiry = Duration.ofMinutes(1);
                    promise.completeExceptionally(e);
                } finally {
                    synchronized (values) { values.put(key, new Entry<>(promise, Instant.now().plus(expiry))); }
                }
            }
            return promise.join();
        }
    }
}
