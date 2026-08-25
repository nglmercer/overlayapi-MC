package dev.streamoverlay;

import dev.streamoverlay.alert.ElementFactory;
import dev.streamoverlay.alert.ElementSpec;
import dev.streamoverlay.alert.ElementType;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.media.AudioHandle;
import dev.streamoverlay.media.AudioOptions;
import dev.streamoverlay.media.BackendCapabilities;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaBackend;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.MediaSource;
import dev.streamoverlay.media.VideoHandle;
import dev.streamoverlay.media.VideoOptions;
import dev.streamoverlay.media.image.ImagePipeline;
import dev.streamoverlay.overlay.Anchor;
import dev.streamoverlay.overlay.FailedOverlayElement;
import dev.streamoverlay.overlay.OverlayElement;
import dev.streamoverlay.overlay.OverlayLayout;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ElementFactoryTest {

    @Test
    void aFailedAudioElementDoesNotDiscardValidSiblings() throws Exception {
        ModConfig config = ModConfig.defaults().validated();
        ElementFactory factory = new ElementFactory(new FailingAudioBackend(), null,
                new dev.streamoverlay.security.UrlPolicy(config.media()), config);

        ElementSpec backdrop = new ElementSpec("backdrop", ElementType.SOLID, null,
                OverlayLayout.pixels(Anchor.TOP_LEFT, 0, 0, 100, 40), 0, 1.0f, 1.0f,
                false, 0xFFFFFFFF);
        ElementSpec sound = new ElementSpec("sound", ElementType.AUDIO,
                new dev.streamoverlay.alert.SourceSpec.Asset("alerts/missing.ogg"), null,
                Integer.MIN_VALUE, 1.0f, 1.0f, false, 0);

        List<OverlayElement> elements = factory.build(List.of(backdrop, sound), java.util.Map.of());

        assertEquals(2, elements.size());
        assertEquals("backdrop", elements.getFirst().id());
        assertInstanceOf(FailedOverlayElement.class, elements.get(1));
        assertEquals(dev.streamoverlay.overlay.OverlayState.FAILED, elements.get(1).state());
        assertEquals(dev.streamoverlay.overlay.OverlayState.NEW, elements.getFirst().state());
    }

    private static final class FailingAudioBackend implements MediaBackend {
        @Override
        public BackendCapabilities capabilities() {
            return BackendCapabilities.imagesAndSoundOnly("test");
        }

        @Override
        public ImageHandle loadImage(MediaSource source, ImageLoadOptions options) {
            throw new UnsupportedOperationException();
        }

        @Override
        public VideoHandle createVideo(MediaSource source, VideoOptions options) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AudioHandle createAudio(MediaSource source, AudioOptions options) throws MediaException {
            throw new MediaException("asset could not be read");
        }

        @Override
        public void close() {
        }
    }
}
