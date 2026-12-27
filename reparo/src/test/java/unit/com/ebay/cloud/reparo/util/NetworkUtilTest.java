package unit.com.ebay.cloud.reparo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URI;
import java.net.URL;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import org.apache.http.HttpHost;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;

import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

/**
 * Tests for NetworkUtil Class
 *
 * @author jjana
 *
 */
public class NetworkUtilTest {

    private static String BAD_URL_WITHOUT_CONTEXT = "http://dummy:6080";
    private static String GOOD_URL = "http://www.ebay.com";
    private static String BAD_URL = "http://www.google.com/dummy";

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }

    /**
     * Tests portActive method, which verifies whether the port is active
     */
    @Test
    public void testPortActive() {

        StringBuilder buf = new StringBuilder();
        Assert.assertTrue("Cannot access ebay.com", 
            NetworkUtil.portActive(GOOD_URL, buf, NetworkUtil.CONNECT_TIMEOUT));
        assertEquals("", buf.toString());

        StringBuilder buf1 = new StringBuilder();
        Assert.assertFalse(NetworkUtil
                .portActive(BAD_URL_WITHOUT_CONTEXT, buf1, NetworkUtil.CONNECT_TIMEOUT));
        assertEquals("Not able to resolve host dummy:6080", buf1.toString());

    }

	@Test
	public void testGetHost() throws Exception {
		HttpHost httpHost = NetworkUtil.getHost(new URL(GOOD_URL));
		assertEquals(80, httpHost.getPort());

		httpHost = NetworkUtil.getHost(new URL("https://ebay.com"));
		assertEquals(443, httpHost.getPort());

		httpHost = NetworkUtil.getHost(new URL("https://ebay.com:90/"));
		assertEquals(90, httpHost.getPort());
	}

    /**
     * Tests disableCertificateValidation method, which disables the
     * certification validation
     *
     */
    @Test
    public void testDisableCertificateValidation() {

        NetworkUtil.disableCertificateValidation();

        // Check whether the SSL socket verifies certificates
        try {
            SSLSocketFactory sslSocketFactory = HttpsURLConnection
                    .getDefaultSSLSocketFactory();

            URI uri = new URI(PaasContext.getProperty("reparo.uri"));

            SSLSocket socket = (SSLSocket) sslSocketFactory.createSocket(
                    uri.getHost(), uri.getPort());

            Writer out = new OutputStreamWriter(socket.getOutputStream());
            // https requires the full URL in the GET line
            out.write("GET / HTTP/1.0\\r\\\n");
            out.write("\\r\\n");
            out.flush();

            assertNotNull("Certificates are not disabled",
                    socket.getInputStream());

            out.close();
            socket.close();

        } catch (Exception e) {
            return;
        }

    }

    /**
     * Tests checkURL method, which verifies whether the URL return HTTP OK
     * response
     *
     * @throws Exception
     */
    @Test
    public void testCheckURL() throws Exception {

        Assert.assertTrue("ebay.com URL is not returning HTTP OK", NetworkUtil
                .checkURL(GOOD_URL, NetworkUtil.OpType.HEAD, NetworkUtil.CHECK_TIMEOUT));

        Assert.assertFalse(NetworkUtil.checkURL(BAD_URL, NetworkUtil.OpType.HEAD, NetworkUtil.CHECK_TIMEOUT));

    }

    /**
     * Tests 'call' method, which executes an URL and returns response
     *
     * @throws Exception
     */
    @Test
    public void testCall() throws Exception {

        String result = NetworkUtil.perform(GOOD_URL, null, NetworkUtil.OpType.GET, 
            null, null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);

        Assert.assertTrue("ebay.com GOOD URL is returned result", result != null);
        Assert.assertTrue("ebay.com GOOD URL is not returning right response.",
            result.contains("ebay"));
    }

}
