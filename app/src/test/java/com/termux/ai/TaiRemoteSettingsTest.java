package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.HashMap;
import java.util.Map;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import android.app.Application;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiRemoteSettingsTest {
    private SharedPreferences prefs;
    private TaiRemoteSettings settings;
    private final PlainKeys keys = new PlainKeys();

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        prefs = context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        settings = new TaiRemoteSettings(prefs, new TaiSecretStore(keys, new MapStorage()));
    }

    @Test
    public void configured_needsAnAllowedAddressAndAModel() {
        assertFalse(settings.isConfigured());
        settings.setBaseUrl("http://api.example.com/v1");
        settings.setModelId("gpt-4o-mini");
        assertFalse(settings.isConfigured());
        settings.setBaseUrl("https://api.example.com/v1/");
        assertEquals("https://api.example.com/v1", settings.baseUrl());
        assertTrue(settings.isConfigured());
    }

    @Test
    public void format_isTheUsersChoiceElseWhatTheAddressOrServerTold() {
        settings.useAddress("https://ai.example.net/v1");
        assertEquals(TaiRemoteFormat.OPENAI, settings.format());
        settings.setFoundFormat(TaiRemoteFormat.MESSAGES);
        assertEquals(TaiRemoteFormat.MESSAGES, settings.format());
        settings.chooseFormat(TaiRemoteFormat.OPENAI);
        assertEquals(TaiRemoteFormat.OPENAI, settings.format());

        // Another server: neither the choice nor the find is about it. A whole address tells by itself.
        settings.useAddress("https://other.example.net/v1/messages");
        assertEquals("https://other.example.net/v1", settings.baseUrl());
        assertNull(settings.chosenFormat());
        assertEquals(TaiRemoteFormat.MESSAGES, settings.format());
        settings.useAddress("https://other.example.net/v1/chat/completions");
        assertEquals(TaiRemoteFormat.OPENAI, settings.format());
        settings.useAddress("https://api.groq.com/openai/v1/messages");
        assertEquals("a named service has its own", TaiRemoteFormat.OPENAI, settings.format());
    }

    @Test
    public void openAiTakesResponsesOnlyWhenTheUserTypedThatAddress() {
        settings.useAddress("https://api.openai.com/v1");
        assertEquals(TaiRemoteFormat.OPENAI, settings.format());
        settings.useAddress("https://api.openai.com/v1/responses");
        assertEquals("https://api.openai.com/v1", settings.baseUrl());
        assertEquals(TaiRemoteFormat.RESPONSES, settings.format());
        settings.useAddress("https://api.openai.com/v1/chat/completions");
        assertEquals(TaiRemoteFormat.OPENAI, settings.format());
    }

    @Test
    public void anthropicKeepsItsFormatWhateverRequestAddressWasTyped() {
        settings.useAddress("https://api.anthropic.com/v1/chat/completions");
        assertEquals(TaiRemotePresets.ANTHROPIC, settings.preset());
        assertEquals("it has no Format row to put it right", TaiRemoteFormat.MESSAGES, settings.format());
        settings.useAddress("https://api.anthropic.com/v1/responses");
        assertEquals(TaiRemoteFormat.MESSAGES, settings.format());
    }

    @Test
    public void routing_defaultsToPreferRemote() {
        assertTrue(settings.prefersRemote());
        settings.setRouting(TaiRemoteSettings.ROUTING_LOCAL_FIRST);
        assertFalse(settings.prefersRemote());
        settings.setRouting("nonsense");
        assertTrue(settings.prefersRemote());
    }

    @Test
    public void usedModels_areTheServersOwnNewestFirst() {
        settings.setBaseUrl("https://api.example.com/v1");
        for (String model : new String[] {"a", "b", "a", "c", "d", "e"}) settings.setModelId(model);
        assertEquals(java.util.Arrays.asList("e", "d", "c", "a"), settings.usedModels());
        settings.setBaseUrl("https://other.example.com/v1");
        assertTrue(settings.usedModels().isEmpty());
        settings.clearAll();
        assertTrue(settings.usedModels().isEmpty());
    }

    @Test
    public void images_overrideWinsAndANewModelForgetsBoth() {
        settings.setModelId("a");
        settings.setProbedImages(false);
        assertFalse(settings.understandsImages());
        settings.setImagesOverride(true);
        assertTrue(settings.understandsImages());

        settings.setModelId("b");
        assertNull(settings.probedImages());
        assertFalse(settings.understandsImages());
    }

    @Test
    public void key_isNotInPlainPrefsAndRemoveClearsEverything() {
        settings.setBaseUrl("https://api.example.com/v1");
        settings.setModelId("m");
        assertTrue(settings.setApiKey("sk-test-0123456789"));
        settings.setConsentShown(true);
        assertEquals("sk-test-0123456789", settings.apiKey());
        for (Object value : prefs.getAll().values()) {
            assertFalse(String.valueOf(value).contains("sk-test"));
        }

        settings.clearAll();
        assertFalse(settings.hasApiKey());
        assertEquals("", settings.baseUrl());
        assertEquals("", settings.modelId());
        assertFalse(settings.consentShown());
        assertFalse(settings.isConfigured());
    }

    @Test
    public void preset_existingAddressReadsAsItsPresetOrCustom() {
        assertNull(settings.preset());
        settings.setBaseUrl("https://openrouter.ai/api/v1/");
        assertEquals(TaiRemotePresets.OPENROUTER, settings.preset());
        settings.setBaseUrl("http://192.168.1.20:11434/v1");
        assertEquals(TaiRemotePresets.CUSTOM, settings.preset());
    }

    @Test
    public void use_takesTheServicesAddressModelAndKeyTogether() {
        assertTrue(settings.use(TaiRemotePresets.GROQ, " test-key "));
        assertEquals(TaiRemotePresets.GROQ, settings.preset());
        assertEquals(TaiRemotePresets.GROQ.baseUrl, settings.baseUrl());
        assertEquals("test-key", settings.apiKey());

        assertTrue(settings.use(TaiRemotePresets.MISTRAL, "another-key"));
        assertEquals(TaiRemotePresets.MISTRAL.baseUrl, settings.baseUrl());
        assertEquals("another-key", settings.apiKey());
    }

    /** With the keystore refusing: the old server's key is never left beside the new service. */
    @Test
    public void use_neverLeavesTheOldKeyBesideTheNewAddress() {
        settings.useAddress("https://my.server.example/v1");
        settings.setModelId("mine");
        assertTrue(settings.setApiKey("my-servers-key"));

        keys.refuse = true;
        assertFalse(settings.use(TaiRemotePresets.NVIDIA, "nvidia-key"));

        assertEquals(TaiRemotePresets.NVIDIA.baseUrl, settings.baseUrl());
        keys.refuse = false;
        assertNull("the old key is gone", settings.apiKey());
    }

    @Test
    public void useAddress_keepsTheModelBetweenTheUsersOwnServersAndTheKeyOnTheSameOne() {
        settings.useAddress("https://my.server.example/v1");
        settings.setModelId("mine");
        assertTrue(settings.setApiKey("my-servers-key"));
        assertNull("another path", settings.replacedByAddress("https://my.server.example/api/v1"));
        settings.useAddress("https://My.server.example:443/api/v1");
        assertEquals("my-servers-key", settings.apiKey());

        for (String other : new String[] {"https://moved.example/v1/", "https://my.server.example:8443/v1", "http://my.server.example/v1"}) {
            assertEquals(other, settings.baseUrl(), settings.replacedByAddress(other));
        }
        settings.useAddress("https://moved.example/v1/");
        assertEquals("https://moved.example/v1", settings.baseUrl());
        assertEquals("mine", settings.modelId());
        assertFalse(settings.hasApiKey());
        assertNull("no key to lose", settings.replacedByAddress("https://my.server.example/v1"));

        assertTrue(settings.use(TaiRemotePresets.GOOGLE, "google-key"));
        settings.setModelId("gemini-flash-lite-latest");
        settings.useAddress("https://my.server.example/v1");
        assertEquals("", settings.modelId());
        assertFalse(settings.hasApiKey());
    }

    /** A restored backup writes the address behind the settings' back; the key on the phone is the old server's. */
    @Test
    public void aKeyIsNeverGivenToAnotherServer() {
        settings.useAddress("https://my.server.example/v1");
        assertTrue(settings.setApiKey("my-servers-key"));
        prefs.edit().remove("tai_remote_key_server").commit(); // As an earlier build left it.
        assertEquals("my-servers-key", settings.apiKey());
        prefs.edit().putString(TaiRemoteSettings.KEY_BASE_URL, "https://other.example/v1").commit();
        assertNull(settings.apiKey());
        assertFalse(settings.hasApiKey());
        assertEquals("still kept out of logs", "my-servers-key", settings.apiKeyToHide());
        prefs.edit().putString(TaiRemoteSettings.KEY_BASE_URL, "https://my.server.example/v1").commit();
        assertEquals("my-servers-key", settings.apiKey());
    }

    @Test
    public void theYesToNotificationsIsForTheServerItWasGivenFor() {
        settings.useAddress("https://my.server.example/v1");
        assertNull(settings.sendsNotifications());
        settings.setSendsNotifications(true);
        assertEquals(Boolean.TRUE, settings.sendsNotifications());
        prefs.edit().putString(TaiRemoteSettings.KEY_BASE_URL, "https://other.example/v1").commit();
        assertNull(settings.sendsNotifications());
        settings.useAddress("https://third.example/v1");
        assertNull(settings.sendsNotifications());
    }

    @Test
    public void replacedBy_namesWhatIsSetUpNow() {
        assertNull("nothing to replace", settings.replacedBy(TaiRemotePresets.GROQ));
        assertTrue(settings.use(TaiRemotePresets.MISTRAL, "mistral-key"));
        assertEquals("Mistral", settings.replacedBy(TaiRemotePresets.GROQ));
        assertNull("in use already", settings.replacedBy(TaiRemotePresets.MISTRAL));
    }

    /** A test's request goes out as things stood when it began, and its answer counts only while they still do. */
    @Test
    public void connection_isTheAddressKeyAndModelAsTheyStoodTogether() {
        assertTrue(settings.use(TaiRemotePresets.GROQ, "old-key"));
        settings.setModelId("a-model");
        TaiRemoteSettings.Connection before = settings.connection();
        assertEquals(before, settings.connection());

        assertTrue(settings.use(TaiRemotePresets.OPENROUTER, "new-key"));
        assertEquals(TaiRemotePresets.GROQ.baseUrl, before.baseUrl);
        assertEquals("the old service's own key, never the new one", "old-key", before.apiKey);
        assertEquals("a-model", before.modelId);
        assertNotEquals(before, settings.connection());
    }

    private static final class PlainKeys implements TaiSecretStore.KeySource {
        @Nullable private SecretKey key;
        /** The keystore refuses: no secret can be stored. */
        boolean refuse;

        @NonNull
        @Override
        public SecretKey getOrCreate() throws java.security.GeneralSecurityException {
            if (refuse) throw new java.security.GeneralSecurityException("refused");
            if (key == null) {
                KeyGenerator generator = KeyGenerator.getInstance("AES");
                generator.init(256);
                key = generator.generateKey();
            }
            return key;
        }

        @Override
        public void reset() {
            key = null;
        }
    }

    private static final class MapStorage implements TaiSecretStore.Storage {
        private final Map<String, String> values = new HashMap<>();

        @Nullable
        @Override
        public String read(@NonNull String name) {
            return values.get(name);
        }

        @Override
        public void write(@NonNull String name, @NonNull String value) {
            values.put(name, value);
        }

        @Override
        public void remove(@NonNull String name) {
            values.remove(name);
        }
    }
}
