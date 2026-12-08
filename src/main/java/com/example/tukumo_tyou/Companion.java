package com.example.tukumo_tyou;

import java.util.List;

/** Normal still images match animation-manifest.json staticFallbacks.base. */
public record Companion(String id, String label, String staticPath) {
    public static final List<Companion> OPTIONS = List.of(
            new Companion("kappa", "河童", "characters/kappa/static/kappa-base.png"),
            new Companion("bake-tanuki", "化け狸", "characters/bake-tanuki/static/bake-tanuki-human-base.png"),
            new Companion("old-ledger", "古帳面の付喪神", "characters/old-ledger/static/old-ledger-base.png"),
            new Companion("patchwork-mask", "忘れ面・継ぎ布の妖怪", "characters/patchwork-mask/static/patchwork-mask-base.png"));

    public static Companion find(String id) {
        return OPTIONS.stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    public String imageUrl() { return "/images/companions/" + staticPath; }
    public String getImageUrl() { return imageUrl(); }
}
