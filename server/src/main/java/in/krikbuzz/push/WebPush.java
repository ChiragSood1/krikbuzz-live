package in.krikbuzz.push;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.security.*;
import java.time.Duration;
import java.util.Set;
import nl.martijndwars.webpush.*;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

final class WebPush extends AbstractPushService<WebPush> {
    private static final Set<String> HOSTS=Set.of("fcm.googleapis.com","updates.push.services.mozilla.com",
            "web.push.apple.com");
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    WebPush(String pub,String secret,String subject) throws GeneralSecurityException {
        Security.addProvider(new BouncyCastleProvider());
        setPublicKey(pub);
        setPrivateKey(secret);
        setSubject(subject);
    }

    static boolean allowed(String endpoint) {
        try {
            URI uri=URI.create(endpoint);
            return endpoint.length()<=1800 && "https".equals(uri.getScheme()) && uri.getHost()!=null
                    && HOSTS.contains(uri.getHost()) && uri.getUserInfo()==null && uri.getPort()==-1
                    && uri.getFragment()==null && uri.getPath().length()>1;
        } catch (RuntimeException invalid) { return false; }
    }

    java.net.http.HttpRequest request(String endpoint,String key,String auth,byte[] payload) throws Exception {
        if (!allowed(endpoint)) throw new IllegalArgumentException();
        var encrypted=prepareRequest(new Notification(endpoint,key,auth,payload,60),Encoding.AES128GCM);
        var request=java.net.http.HttpRequest.newBuilder(URI.create(encrypted.getUrl()))
                .timeout(Duration.ofSeconds(5));
        encrypted.getHeaders().forEach(request::header);
        return request.POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(encrypted.getBody())).build();
    }

    int send(String endpoint,String key,String auth,byte[] payload) throws Exception {
        return http.send(request(endpoint,key,auth,payload),HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
