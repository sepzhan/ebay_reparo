package com.ebay.cloud.reparo.test;

import java.util.HashMap;
import java.util.List;
import org.apache.commons.lang.time.DurationFormatUtils;
import org.junit.Test;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import junit.framework.Assert;

public class CMSNodeServerTest {
    private static final TestManager s_tm = TestManager.getInstance();
    private StringBuilder m_nodeserverdiff;
    private StringBuilder m_rackdiff;
    private StringBuilder m_vmdiff;
    int nspasspercentage;
    int vmpasspercentage;
    private HashMap<String, Integer> highlightmap;
    
    @Test
    public void testNodeServer() throws Exception {
        m_nodeserverdiff = new StringBuilder();
        m_rackdiff = new StringBuilder();
        m_vmdiff = new StringBuilder();
        highlightmap = s_tm.get_highlightnumbers();
        s_tm.addStatus("----------NodeServer Comparison ODB/CMS--------");
        Assert.assertTrue("CMSNodeServerTest suite cannot be run in production!", !PaasContext.isProduction());
        StateServer stateserver = StateServer.getInstance();
        boolean match = compareRacks(stateserver);
        s_tm.addStatus("\n ................ RACK Report ................\n");
        s_tm.addStatus(m_rackdiff.toString());
        if (match) {
            s_tm.addStatus("Comparison Successfull!");
        } else {
            s_tm.addStatus("\n ..............NodeServer Report..........\n");
            s_tm.addStatus(m_nodeserverdiff.toString());
            s_tm.addStatus("\n...............VirtualMachine Report...........\n");
            s_tm.addStatus(m_vmdiff.toString());
        }
        float avgpasspercentage = (nspasspercentage + vmpasspercentage) / 2;
        s_tm.setPasspercentage(Float.toString(avgpasspercentage));
        Assert.assertTrue("NodeServers from ODB and CMS match.", match);
        s_tm.addStatus(" &rarr; DONE");
        s_tm.set_highlightnumbers(highlightmap);
    }

    private boolean compareRacks(StateServer stateserver) throws Exception {
        long start = System.currentTimeMillis();
        EntityResult odbracks = stateserver.racks(StateServer.SOURCE.ODB);
        s_tm.addStatus(" ODB Rack Read [" + odbracks.getTotalNum() + "] " +
            DurationFormatUtils.formatDurationHMS(System.currentTimeMillis() - start));
        start = System.currentTimeMillis();
        EntityResult cmsracks = stateserver.racks(StateServer.SOURCE.CMS);
        s_tm.addStatus(" CMS Rack Read [" + cmsracks.getTotalNum() + "] " +
            DurationFormatUtils.formatDurationHMS(System.currentTimeMillis() - start));
        boolean match = CMSUtil.compareEntities("Racks", "-", odbracks, cmsracks, m_rackdiff, highlightmap);
        List < Entity > racks = CMSUtil.buildMatchList(CMSUtil.buildMap(odbracks),
            CMSUtil.buildMap(cmsracks));
        if (!compareNodeServers(stateserver, racks)) {
            match = false;
        }
        return match;
    }

    private boolean compareNodeServers(StateServer stateserver, List < Entity > racks) throws Exception {
        s_tm.addStatus(" Comparing " + racks.size() + " matching Racks");
        int count = 0;
        long otime = 0;
        long ototal = 0;
        long ctime = 0;
        long ctotal = 0;
        int diffcount = 0;
        long ovmcount = 0;
        long cvmcount = 0;
        boolean match = true;
        int vmdiffcount = 0;
        for (Entity rack: racks) {
            count++;
            long start = System.currentTimeMillis();
            EntityResult odbassets = stateserver.assets(rack.getName(),
                true, StateServer.SOURCE.ODB);
            ototal += odbassets.getTotalNum();
            otime += (System.currentTimeMillis() - start);
            start = System.currentTimeMillis();
            EntityResult cmsassets = stateserver.assets(rack.getName(),
                true, StateServer.SOURCE.CMS);
            ctime += (System.currentTimeMillis() - start);
            ctotal += cmsassets.getTotalNum();
            List < Entity > assets = CMSUtil.buildMatchList(CMSUtil.buildMap(odbassets),
                CMSUtil.buildMap(cmsassets));
            for (Entity asset: assets) {
                EntityResult odbresult = stateserver.nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE
                    .ODB);
                EntityResult cmsresult = stateserver.nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE
                    .CMS);
                if (!CMSUtil.compareEntities("NodeServer", asset.getName(), odbresult, cmsresult,
                    m_nodeserverdiff, highlightmap)) {
                    diffcount++;
                    match = false;
                }

                if (odbresult != null && odbresult.getTotalNum() > 0 && cmsresult != null && cmsresult.getTotalNum() >
                    0) {
                    if (odbresult.getFirst().getName().equalsIgnoreCase(cmsresult.getFirst().getName())) {
                        EntityResult odbvmresult = stateserver.virtualMachinesOnServer(odbresult.getFirst().getName(),
                            StateServer.SOURCE.ODB);
                        ovmcount += odbvmresult.getTotalNum();
                        EntityResult cmsvmresult = stateserver.virtualMachinesOnServer(odbresult.getFirst().getName(),
                            StateServer.SOURCE.CMS);
                        cvmcount += cmsvmresult.getTotalNum();
                        if (!CMSUtil.compareEntities("VirtualMachine", odbresult.getFirst().getName(),
                            odbvmresult, cmsvmresult, m_vmdiff, highlightmap)) {
                            vmdiffcount++;
                            match = false;
                        }
                    }
                }
            }
        }
        nspasspercentage = Math.round((ototal - diffcount) * 100/ototal);
        vmpasspercentage = Math.round((ototal - vmdiffcount) * 100/ototal);
        s_tm.addStatus(" ODB NodeServer Read [" + ototal + "] " +
            DurationFormatUtils.formatDurationHMS(otime));
        s_tm.addStatus(" CMS NodeServer Read [" + ctotal + "] " +
            DurationFormatUtils.formatDurationHMS(ctime));
        s_tm.addStatus(" Assets with NodeServer differences: " + diffcount);
        s_tm.addStatus(" ODB VirtualMachine Read [" + ovmcount + "] " +
            DurationFormatUtils.formatDurationHMS(otime));
        s_tm.addStatus(" CMS VirtualMachine Read [" + cvmcount + "] " +
            DurationFormatUtils.formatDurationHMS(ctime));
        s_tm.addStatus("Assets with VirtualMachine differences: " + vmdiffcount);
        return match;
    }
}