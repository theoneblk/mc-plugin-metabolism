package dev.example.metabolism.command;

import net.kyori.adventure.text.TextComponent;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MetabolismCommandTest {

    private final MetabolismCommand command = new MetabolismCommand(null);

    private static CommandSender senderWith(String... permissions) {
        return (CommandSender) Proxy.newProxyInstance(MetabolismCommandTest.class.getClassLoader(),
                new Class<?>[] {CommandSender.class}, (proxy, method, args) ->
                        method.getName().equals("hasPermission") ? Set.of(permissions).contains(args[0]) : null);
    }

    @Test
    void viewingSomeoneElseNeedsItsOwnPermission() {
        List<String> messages = new ArrayList<>();
        CommandSender player = (CommandSender) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {CommandSender.class}, (proxy, method, args) -> {
                    if (method.getName().equals("sendMessage")) {
                        messages.add(((TextComponent) args[0]).content());
                    }
                    return method.getName().equals("hasPermission") ? args[0].equals("metabolism.balance") : null;
                });
        command.onCommand(player, null, "metabolism", new String[] {"balance", "Someone"});
        assertEquals(List.of("You can only view your own."), messages);
    }

    private List<String> complete(CommandSender sender, String... args) {
        return command.onTabComplete(sender, null, "metabolism", args);
    }

    @Test
    void suggestionsMatchWhatWasTypedAndWhatTheSenderMayUse() {
        CommandSender player = senderWith("metabolism.balance");
        CommandSender admin = senderWith("metabolism.balance", "metabolism.admin");
        assertEquals(List.of("balance", "status", "food", "display"), complete(player, ""));
        assertEquals(List.of(), complete(player, "re"));
        assertEquals(List.of("reset", "reload"), complete(admin, "RE"));
    }

    @Test
    void playerNamesAreSuggestedOnlyWhereOneIsTaken() {
        CommandSender player = senderWith("metabolism.balance");
        assertNull(complete(senderWith("metabolism.balance", "metabolism.balance.others"), "status", ""));
        assertNull(complete(senderWith("metabolism.admin"), "reset", ""));
        assertEquals(List.of(), complete(player, "status", ""));
        assertEquals(List.of(), complete(player, "food", ""));
        assertEquals(List.of(), complete(player, "reset", ""));
    }
}
