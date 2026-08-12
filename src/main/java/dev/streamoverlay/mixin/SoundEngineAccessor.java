package dev.streamoverlay.mixin;

import com.mojang.blaze3d.audio.Library;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Reaches the OpenAL library the game already initialised.
 *
 * <p>Reusing it is what keeps this mod from opening a second audio device, which would cost
 * memory and could steal the output device from the game.
 */
@Mixin(SoundEngine.class)
public interface SoundEngineAccessor {
    @Accessor("library")
    Library streamoverlay$library();
}
