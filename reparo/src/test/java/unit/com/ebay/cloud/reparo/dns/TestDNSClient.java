package unit.com.ebay.cloud.reparo.dns;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import org.apache.commons.io.IOUtils;
import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.dns.DnsClient;

public class TestDNSClient {

    @Test
    public void testParseDNSZoneResult() throws IOException {
        InputStream is = TestDNSClient.class.getResourceAsStream("/test_dnszone.json");
        String data = IOUtils.toString(is);
        Set<String> s = new HashSet<>();
        long now = System.currentTimeMillis();
        DnsClient.parseDNSZoneResult(s, data);
        System.out.println(String.format("gson time: %d", (System.currentTimeMillis() - now)/1000));
        System.out.println(s.size());
        System.out.println(s);
        Assert.assertEquals(3, s.size());
        for(String ss:s){
            if (ss.contains("stratus.phx.ebay.com")){
                System.out.println(ss);
                System.out.println(ss.equals("stratus.phx.ebay.com"));
            }
        }
        Assert.assertTrue(s.contains("stratus.phx.ebay.com"));

    }

}
