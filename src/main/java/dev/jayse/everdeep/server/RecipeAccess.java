package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class RecipeAccess {
    private RecipeAccess() {}

    public static boolean allows(Level level, ItemStack result) {
        if (!(level instanceof ServerLevel world)) return true;
        String id = BuiltInRegistries.ITEM.getKey(result.getItem()).toString();
        if (!PermanentRewards.RECIPES.containsKey(id)) return true;
        var data = SiegeData.get(world.getServer());
        return data.readable() && data.siege().canCraft(id);
    }

    static boolean refreshAfter(Participant.Notice notice) {
        return notice.event() == Participant.Event.PERMANENT_RESULT
                || notice.event() == Participant.Event.UPDATE && notice.view().stage() == Siege.Stage.DEFEAT;
    }

    static void sync(Siege siege, ServerPlayer player) {
        sync(siege, player.getRecipeBook()::contains, player::awardRecipesByKey, ids -> {
            var recipes = player.server.getRecipeManager();
            player.resetRecipes(ids.stream().flatMap(id -> recipes.byKey(id).stream()).toList());
        });
    }

    static void sync(Siege siege, Predicate<ResourceLocation> known, Consumer<List<ResourceLocation>> grant,
                     Consumer<List<ResourceLocation>> revoke) {
        var add = new ArrayList<ResourceLocation>();
        var remove = new ArrayList<ResourceLocation>();
        for (String id : PermanentRewards.RECIPES.keySet()) {
            var key = ResourceLocation.parse(id);
            boolean unlocked = siege.canCraft(id);
            if (known.test(key) != unlocked) (unlocked ? add : remove).add(key);
        }
        if (!remove.isEmpty()) revoke.accept(remove);
        if (!add.isEmpty()) grant.accept(add);
    }
}
