package dev.streamoverlay.alert;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.audio.AudioElement;
import dev.streamoverlay.media.AudioOptions;
import dev.streamoverlay.media.MediaBackend;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.MediaSource;
import dev.streamoverlay.media.VideoOptions;
import dev.streamoverlay.media.image.ImagePipeline;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.ImageElement;
import dev.streamoverlay.overlay.OverlayElement;
import dev.streamoverlay.overlay.SolidColorElement;
import dev.streamoverlay.overlay.VideoElement;
import dev.streamoverlay.security.PolicyException;
import dev.streamoverlay.security.UrlPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns validated {@link ElementSpec}s into live overlay elements.
 *
 * <p>This is where template variables are resolved and where every source is finally checked
 * against the URL and asset-path policies. Runs on the client thread as part of executing a
 * command, so it starts asynchronous loads but never waits for them.
 */
public final class ElementFactory {
    private final MediaBackend backend;
    private final ImagePipeline imagePipeline;
    private final UrlPolicy urlPolicy;
    private final ModConfig config;

    public ElementFactory(MediaBackend backend, ImagePipeline imagePipeline, UrlPolicy urlPolicy,
                          ModConfig config) {
        this.backend = backend;
        this.imagePipeline = imagePipeline;
        this.urlPolicy = urlPolicy;
        this.config = config;
    }

    /** Thrown when a spec cannot be realised; the whole alert is then rejected. */
    public static class BuildException extends Exception {
        public BuildException(String message) {
            super(message);
        }
    }

    /**
     * Builds every element of an alert.
     *
     * <p>If any element fails, the ones already built are disposed before the exception
     * propagates — a half-built alert must not leak textures or decoders.
     */
    public List<OverlayElement> build(List<ElementSpec> specs, Map<String, String> variables)
            throws BuildException {
        List<OverlayElement> built = new ArrayList<>(specs.size());
        try {
            for (ElementSpec spec : specs) {
                built.add(buildOne(spec, variables));
            }
            return built;
        } catch (BuildException | RuntimeException e) {
            for (OverlayElement element : built) {
                element.close();
            }
            throw e;
        }
    }

    private OverlayElement buildOne(ElementSpec spec, Map<String, String> variables)
            throws BuildException {
        return switch (spec.type()) {
            case SOLID -> new SolidColorElement(spec.id(), spec.zIndex(), spec.opacity(),
                    spec.layout(), spec.argb());
            case IMAGE -> new ImageElement(spec.id(), spec.zIndex(), spec.opacity(), spec.layout(),
                    imagePipeline.load(resolve(spec.source(), variables)));
            case VIDEO -> buildVideo(spec, variables);
            case AUDIO -> buildAudio(spec, variables);
        };
    }

    private OverlayElement buildVideo(ElementSpec spec, Map<String, String> variables)
            throws BuildException {
        if (!backend.capabilities().supportsVideo()) {
            throw new BuildException("the active media backend cannot play video");
        }
        VideoOptions options = new VideoOptions(
                spec.loop(),
                spec.volume() * config.audio().masterVolume(),
                config.media().maxVideoWidth(),
                config.media().maxVideoHeight(),
                !backend.capabilities().supportsVideoAudio());
        try {
            return new VideoElement(spec.id(), spec.zIndex(), spec.opacity(), spec.layout(),
                    backend.createVideo(resolve(spec.source(), variables), options));
        } catch (MediaException e) {
            throw new BuildException("video element '" + spec.id() + "': " + e.getMessage());
        }
    }

    private OverlayElement buildAudio(ElementSpec spec, Map<String, String> variables)
            throws BuildException {
        AudioOptions options = new AudioOptions(spec.volume(), spec.loop());
        try {
            return new AudioElement(spec.id(),
                    backend.createAudio(resolve(spec.source(), variables), options),
                    spec.volume() * config.audio().masterVolume());
        } catch (MediaException e) {
            throw new BuildException("audio element '" + spec.id() + "': " + e.getMessage());
        }
    }

    /**
     * Resolves a source spec to a validated {@link MediaSource}.
     *
     * <p>A variable's value is classified by scheme: {@code http(s)://} makes it a remote URL,
     * anything else is treated as a logical asset path. Both branches are validated, so a hostile
     * variable can reach neither an arbitrary scheme nor an arbitrary file.
     */
    MediaSource resolve(SourceSpec spec, Map<String, String> variables) throws BuildException {
        return switch (spec) {
            case SourceSpec.Asset asset -> new MediaSource.Asset(asset.path());
            case SourceSpec.Remote remote -> remoteSource(remote.url());
            case SourceSpec.Variable variable -> {
                String value = variables.get(variable.name());
                if (value == null || value.isBlank()) {
                    throw new BuildException("variable '" + variable.name() + "' was not supplied");
                }
                String lowered = value.toLowerCase(Locale.ROOT);
                if (lowered.startsWith("http://") || lowered.startsWith("https://")) {
                    yield remoteSource(value);
                }
                yield new MediaSource.Asset(value);
            }
        };
    }

    private MediaSource remoteSource(String url) throws BuildException {
        try {
            return new MediaSource.Remote(urlPolicy.check(url));
        } catch (PolicyException e) {
            StreamOverlay.LOGGER.info("Rejected remote media URL: {}", e.getMessage());
            throw new BuildException("remote media rejected: " + e.getMessage());
        }
    }
}
