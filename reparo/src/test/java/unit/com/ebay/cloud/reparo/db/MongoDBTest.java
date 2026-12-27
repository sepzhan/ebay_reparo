package unit.com.ebay.cloud.reparo.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;

import com.ebay.cloud.reparo.db.mongo.data.MongoAssetOperationCandidateDao;
import com.ebay.cloud.reparo.db.mongo.data.MongoPowerConsumptionStateDao;
import com.ebay.cloud.reparo.db.mongo.data.MongoSaltAuditData;
import com.ebay.cloud.reparo.db.mongo.data.MongoSaltAuditDataDao;
import com.ebay.cloud.reparo.db.mongo.data.PowerConsumptionState;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class MongoDBTest {

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }

    @Test
    @Ignore
    public void readPowerDatatest(){
        List<String> assetId = new ArrayList<String>();
        assetId.add("ASSET00504580");
        List<PowerConsumptionState> result = MongoPowerConsumptionStateDao.getInstance().readLastPowerData(assetId);

        System.out.println(result.size());

    }

    @Test
    @Ignore
    public void readPowerHistoryDatatest(){
        List<String> assetId = new ArrayList<String>();
        assetId.add("ASSET00504580");
        Map<String,List<PowerConsumptionState>> result = MongoPowerConsumptionStateDao.getInstance().readPowerConsumptionHistory(assetId,null,null,1000,0);

        System.out.println(result.size());

    }


    @Test
    @Ignore
    public void addPowerConsumptionReadingCandidate(){
        List<String> assetId = new ArrayList<>();
        assetId.add("ASSET00504580");
        assetId.add("ASSET00504581");
        assetId.add("ASSET00504582");
        assetId.add("ASSET00504583");
        assetId.add("ASSET00504584");
        assetId.add("ASSET00504585");
        assetId.add("ASSET00504586");
        assetId.add("ASSET00504587");
        assetId.add("ASSET00504588");
        assetId.add("ASSET00504589");

        MongoAssetOperationCandidateDao.getInstance().addToPowerReadingSharkAssetList(assetId);
    }


    @Test
    @Ignore
    public void readPowerConsumptionReadingCandidate(){
        List<String> assets = MongoAssetOperationCandidateDao.getInstance().getPowerReadingSharkCandidates();
        assertNotNull(assets);
        assertEquals(assets.size(),10);
    }

    @Test
    @Ignore
    public void testIfAssetInPowerReadingSharkJob(){
        Boolean isACandidate = MongoAssetOperationCandidateDao.getInstance().isPowerReadingCandidate("ASSET00504581");
        assertTrue(isACandidate);
    }

    @Test
    public void createJobTest(){
        MongoSaltAuditDataDao.getInstance().createJob("minios-8GDF322.stratus.phx.ebay.com","34668");
    }

    @Test
    public void updateJobTimeout(){
        String jobDetail = "{\n" +
                "    \"return\": [\n" +
                "        {\n" +
                "            \"User\": \"saltapiuser\",\n" +
                "            \"Function\": \"cmd.run\",\n" +
                "            \"Result\": {},\n" +
                "            \"StartTime\": \"2019, Feb 11 20:19:05.136341\",\n" +
                "            \"Target-type\": \"list\",\n" +
                "            \"Arguments\": [\n" +
                "                {\n" +
                "                    \"__kwarg__\": true,\n" +
                "                    \"cmd\": \"if test -d \\/var\\/www\\/minios; then echo 'exist'; else mkdir -p \\/var\\/www; cd \\/var\\/www; git clone --progress -b master https:\\/\\/git.vip.ebay.com\\/os-provisioning\\/minios.git; sleep 1s; chmod -R 777 \\/var\\/www\\/minios; fi\"\n" +
                "                }\n" +
                "            ],\n" +
                "            \"Target\": \"salt-api-proxy\",\n" +
                "            \"jid\": 34668,\n" +
                "            \"Query\": \"minios-8GDF322.stratus.phx.ebay.com\",\n" +
                "            \"Complete\": false\n" +
                "        }\n" +
                "    ]\n" +
                "}";

        MongoSaltAuditDataDao.getInstance().completeJob(jobDetail,true);
    }

    @Test
    public void createJobTest2(){
        MongoSaltAuditDataDao.getInstance().createJob("minios-S294015X8421681D.stratus.rno.ebay.com","34868");
    }
    @Test
    public void updateJobComplete(){
        String jobDetail = "{\n" +
                "      \"return\": [\n" +
                "        {\n" +
                "          \"Target-type\": \"list\",\n" +
                "          \"Result\": {\n" +
                "            \"minios-S294015X8421681D.stratus.rno.ebay.com\": {\n" +
                "              \"retcode\": 0,\n" +
                "              \"return\": \"--2019-02-12 01:36:56--  http://installsvc.vip.ebay.com/scripts/bonnie_test.sh\\nResolving installsvc.vip.ebay.com (installsvc.vip.ebay.com)... 10.174.161.90\\nConnecting to installsvc.vip.ebay.com (installsvc.vip.ebay.com)|10.174.161.90|:80... connected.\\nHTTP request sent, awaiting response... 200 OK\\nLength: 9693 (9.5K) [application/x-sh]\\nSaving to: '/var/www/minios/local/bonnie_test.sh'\\n\\n     0K .........                                             100%  127M=0s\\n\\n2019-02-12 01:36:56 (127 MB/s) - '/var/www/minios/local/bonnie_test.sh' saved [9693/9693]\",\n" +
                "              \"success\": true\n" +
                "            }\n" +
                "          },\n" +
                "          \"Target\": \"salt-api-proxy\",\n" +
                "          \"Function\": \"cmd.run\",\n" +
                "          \"jid\": 34868,\n" +
                "          \"Arguments\": [],\n" +
                "          \"Minions\": [\n" +
                "            \"minios-S294015X8421681D.stratus.rno.ebay.com\"\n" +
                "          ],\n" +
                "          \"StartTime\": \"2019, Feb 12 01:36:56.304687\",\n" +
                "          \"User\": \"root\",\n" +
                "          \"Query\": \"minios-S294015X8421681D.stratus.rno.ebay.com\",\n" +
                "          \"Complete\": true\n" +
                "        }\n" +
                "      ]\n" +
                "    }";

        MongoSaltAuditDataDao.getInstance().completeJob(jobDetail,false);
    }

    @Test
    public void readJobTest(){
        List<MongoSaltAuditData> datas = MongoSaltAuditDataDao.getInstance().readJobs(5);
        assertTrue(datas.size()==3);
        for (MongoSaltAuditData data : datas){
            String json = JacksonUtil.toJSon(data);
            System.out.println(json);
        }
    }
}
