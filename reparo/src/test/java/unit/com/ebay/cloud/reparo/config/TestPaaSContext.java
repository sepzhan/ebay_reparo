package unit.com.ebay.cloud.reparo.config;

import static org.junit.Assert.*;

import org.junit.Test;

import com.ebay.cloud.reparo.config.PaasContext;

public class TestPaaSContext {

    @Test
    public void testServiceID() {
        String data = "/ebay/cronus/software/service_nodes" + 
                "/.ENVirmx4araqqqgg0.reparo-app__ENVirmx4araqqqgg0." + 
                "reparo-app__ENVirmx4araqqqgg0-PHX-CLirmx52a6iul92-10.177.54.45"+
                "/manifests/reparo-1.0.80020/reparo";
        String id = PaasContext.findServiceId(data);
        assertEquals("reparo-app:ENVirmx4araqqqgg0", id);
        
        
    }
    @Test
    public void testServiceID3() {
        String data = "/ebay/cronus/software/service_nodes" + 
                "/.ENVirmx4araqqqgg0.reparo-app__ENVirmx4araqqqgg0-PHX-CLirmx52a6iul92-10.177.54.45." + 
                "reparo-app__ENVirmx4araqqqgg0"+
                "/manifests/reparo-1.0.80020/reparo";
        String id = PaasContext.findServiceId(data);
        assertEquals("reparo-app:ENVirmx4araqqqgg0", id);
        
        
    }
    
    @Test
    public void testServiceID2() {
        String data = "/workspace/reparo/apache-tomcat/bin";
        String id = PaasContext.findServiceId(data);
        assertEquals(null, id);
        
        
    }

}
