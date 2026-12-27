package unit.com.ebay.cloud.reparo.heatmap;

import java.util.ArrayList;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.heatmap.power.PowerCollector;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class PowerCollectorTest {

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }


    @Test
    public void testPowerCollection(){
        ArrayList<String> assetList = new ArrayList<>();
        assetList.add("ASSET00424143");

        PowerCollector collector = new PowerCollector();
        collector.setModal(false);
        collector.setCollectorTargets(assetList);

        collector.loadComponentMetrics();
    }
}
