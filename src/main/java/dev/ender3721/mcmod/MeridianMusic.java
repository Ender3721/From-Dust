package dev.ender3721.mcmod;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registered audio cues. Both rests use the same recording. */
public final class MeridianMusic {
    static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, McMod.ID);
    public static final Music PREPARE = cue("prepare");
    public static final Music BATTLE = cue("battle");
    public static final Music FINALE = cue("finale");

    private static Music cue(String name) {
        var event = SOUNDS.register("music.meridian." + name, SoundEvent::createVariableRangeEvent);
        return new Music(event, 0, 0, true);
    }

    public static Music forPlayer(Progress p) {
        if (!p.inTrial()) return null;
        if (p.restTicks() > 0) return PREPARE;
        return p.phase() == 1 ? BATTLE : FINALE;
    }

    public static boolean owns(ResourceLocation sound) {
        return sound.getNamespace().equals(McMod.ID) && sound.getPath().startsWith("music.meridian.");
    }

    private MeridianMusic() {}
}
