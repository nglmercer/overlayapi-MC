package dev.streamoverlay;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.streamoverlay.alert.AlertRequest;
import dev.streamoverlay.alert.AlertSpecParser;
import dev.streamoverlay.alert.AlertTemplate;
import dev.streamoverlay.alert.ElementType;
import dev.streamoverlay.alert.SourceSpec;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.Anchor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertSpecParserTest {

    private final AlertSpecParser parser =
            new AlertSpecParser(ModConfig.defaults().validated().alerts());

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void parsesTheDocumentedAlertPayload() throws Exception {
        AlertRequest request = parser.parseAlertRequest(json("""
                {
                  "eventId": "evt_124",
                  "durationMs": 5000,
                  "elements": [
                    {
                      "id": "avatar",
                      "type": "image",
                      "source": {"kind": "remote", "url": "https://cdn.example/avatar.webp"},
                      "layout": {"anchor": "TOP_RIGHT", "x": -24, "y": 24, "width": 96, "height": 96},
                      "zIndex": 10,
                      "opacity": 1.0
                    },
                    {
                      "id": "sound",
                      "type": "audio",
                      "source": {"kind": "asset", "path": "alerts/follower.ogg"},
                      "volume": 0.8
                    }
                  ]
                }
                """));

        assertEquals("evt_124", request.eventId());
        assertEquals(5000L, request.durationMs());
        assertEquals(2, request.elements().size());

        var avatar = request.elements().get(0);
        assertEquals(ElementType.IMAGE, avatar.type());
        assertEquals(Anchor.TOP_RIGHT, avatar.layout().anchor());
        assertEquals(10, avatar.zIndex());
        assertInstanceOf(SourceSpec.Remote.class, avatar.source());

        var sound = request.elements().get(1);
        assertEquals(ElementType.AUDIO, sound.type());
        assertEquals(0.8f, sound.volume(), 0.0001);
        assertEquals(null, sound.layout(), "audio has no visual layout");
    }

    @Test
    void parsesAPlayRequestWithVariables() throws Exception {
        var request = parser.parsePlayRequest(json("""
                {"template": "new_follower", "eventId": "evt_1",
                 "variables": {"username": "Alex", "avatarUrl": "https://cdn.example/a.webp"}}
                """));

        assertEquals("new_follower", request.template());
        assertEquals("Alex", request.variables().get("username"));
    }

    @Test
    void parsesATemplateAndFallsBackToTheFileName() throws Exception {
        AlertTemplate template = parser.parseTemplate("new_follower", json("""
                {"durationMs": 4000, "elements": [
                  {"id": "avatar", "type": "image",
                   "source": {"kind": "variable", "name": "avatarUrl"},
                   "layout": {"anchor": "CENTER", "width": 96, "height": 96}}
                ]}
                """));

        assertEquals("new_follower", template.id());
        assertEquals(4000L, template.durationMs());
        assertInstanceOf(SourceSpec.Variable.class, template.elements().get(0).source());
    }

    @Test
    void rejectsUnknownTypesAndSourceKinds() {
        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": "a", "type": "hologram",
                  "source": {"kind": "asset", "path": "x.png"},
                  "layout": {"width": 1, "height": 1}}]}
                """)));

        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": "a", "type": "image",
                  "source": {"kind": "filesystem", "path": "/etc/passwd"},
                  "layout": {"width": 1, "height": 1}}]}
                """)));
    }

    @Test
    void rejectsOutOfRangeOpacityVolumeAndDuration() {
        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": "a", "type": "solid", "opacity": 1.5,
                  "layout": {"width": 10, "height": 10}}]}
                """)));

        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": "a", "type": "audio", "volume": -0.1,
                  "source": {"kind": "asset", "path": "a.ogg"}}]}
                """)));

        // Above the configured maxDurationMs of 30s.
        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"durationMs": 999999, "elements": [{"id": "a", "type": "solid",
                  "layout": {"width": 10, "height": 10}}]}
                """)));
    }

    @Test
    void rejectsEmptyDuplicateAndOverlongElementLists() {
        assertThrows(AlertSpecParser.ValidationException.class,
                () -> parser.parseAlertRequest(json("{\"elements\": []}")));

        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [
                  {"id": "a", "type": "solid", "layout": {"width": 10, "height": 10}},
                  {"id": "a", "type": "solid", "layout": {"width": 10, "height": 10}}
                ]}
                """)));

        StringBuilder many = new StringBuilder("{\"elements\": [");
        for (int i = 0; i < 40; i++) {
            many.append(i > 0 ? "," : "")
                    .append("{\"id\": \"e").append(i)
                    .append("\", \"type\": \"solid\", \"layout\": {\"width\": 1, \"height\": 1}}");
        }
        many.append("]}");
        assertThrows(AlertSpecParser.ValidationException.class,
                () -> parser.parseAlertRequest(json(many.toString())));
    }

    @Test
    void rejectsWrongJsonTypesRatherThanCoercingThem() {
        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": 7, "type": "solid", "layout": {"width": 1, "height": 1}}]}
                """)));

        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": "a", "type": "solid",
                  "layout": {"width": "wide", "height": 1}}]}
                """)));

        assertThrows(AlertSpecParser.ValidationException.class,
                () -> parser.parsePlayRequest(json("{\"template\": \"t\", \"variables\": []}")));
    }

    @Test
    void rejectsOverlongStrings() {
        String longId = "a".repeat(AlertSpecParser.MAX_STRING_LENGTH + 1);
        assertThrows(AlertSpecParser.ValidationException.class, () -> parser.parseAlertRequest(json("""
                {"elements": [{"id": "%s", "type": "solid", "layout": {"width": 1, "height": 1}}]}
                """.formatted(longId))));
    }

    @Test
    void missingRequiredFieldsAreReportedByName() {
        AlertSpecParser.ValidationException error = assertThrows(
                AlertSpecParser.ValidationException.class,
                () -> parser.parsePlayRequest(json("{\"eventId\": \"evt_1\"}")));

        assertTrue(error.getMessage().contains("template"), error.getMessage());
    }
}
