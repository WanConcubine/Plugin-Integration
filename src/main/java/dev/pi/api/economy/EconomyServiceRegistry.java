package dev.pi.api.economy;

public interface EconomyServiceRegistry {

    void install(EconomyService service);

    void uninstall(EconomyService service);
}