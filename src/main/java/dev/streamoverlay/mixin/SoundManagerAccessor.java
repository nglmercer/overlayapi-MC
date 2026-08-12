package dev.streamoverlay.mixin;

import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reaches the sound engine behind {@code SoundManager}.
 *
 * <p>Needed because alert sounds are arbitrary files in the user's config directory rather than
 * registered sound events, so they cannot go through the normal {@code SoundInstance} path.
 */
@Mixin(SoundManager.class)
public interface SoundManagerAccessor {
    @Accessor("soundEngine")
    SoundEngine streamoverlay$soundEngine();
}
