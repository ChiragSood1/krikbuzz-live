package in.krikbuzz.push;

import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class WebPushTest {
    @Test void preparesEncryptedVapidRequestWithoutSending() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        var generator=KeyPairGenerator.getInstance("EC","BC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        var server=generator.generateKeyPair();
        var client=generator.generateKeyPair();
        var base=Base64.getUrlEncoder().withoutPadding();
        var push=new WebPush(base.encodeToString(Utils.encode((org.bouncycastle.jce.interfaces.ECPublicKey)server.getPublic())),
                base.encodeToString(Utils.encode((org.bouncycastle.jce.interfaces.ECPrivateKey)server.getPrivate())),"mailto:test@example.test");
        var request=push.request("https://fcm.googleapis.com/fcm/send/example",
                base.encodeToString(Utils.encode((org.bouncycastle.jce.interfaces.ECPublicKey)client.getPublic())),base.encodeToString(new byte[16]),"wicket".getBytes());
        assertThat(request.headers().firstValue("Content-Encoding")).contains("aes128gcm");
        assertThat(request.headers().firstValue("Authorization").orElse("").startsWith("vapid ")).isTrue();
        assertThat(request.bodyPublisher().orElseThrow().contentLength()).isGreaterThan(6);
        assertThat(WebPush.allowed("https://127.0.0.1/private")).isFalse();
        assertThat(WebPush.allowed("https://fcm.googleapis.com@localhost/path")).isFalse();
    }
}
