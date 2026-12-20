package dev.pi.api.menu;

public interface MenuItemServiceRegistry {

    void install(MenuItemService service);

    void uninstall(MenuItemService service);
}
