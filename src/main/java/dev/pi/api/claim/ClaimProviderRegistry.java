package dev.pi.api.claim;

public interface ClaimProviderRegistry {

    void install(ClaimProvider provider);

    void uninstall(ClaimProvider provider);
}