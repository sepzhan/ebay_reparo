package unit.com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.api.data.Entity;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.codehaus.jackson.JsonNode;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.mockito.Mockito;
import org.springframework.http.*;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

import static org.junit.Assert.*;

public class ValidatePXEBootTaskTest {
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        StateServer stateServer = Mockito.spy(new StateServer());
        StateServer.setInstance(stateServer);
    }

    @Test
    @Ignore
    public void getDhcpJobResultTest(){
        String checkUrl = "https://dhcp.vip.lvs.ebay.com/hooks/mac008cfaf1aee0.reported";
        RestTemplateService restTemplateService = new RestTemplateService();
        final HttpHeaders httpHeaders = new HttpHeaders();
        httpHeaders.add("Content-type","application/json");
        HttpEntity<String> stringEntity = new HttpEntity<String>("", httpHeaders);
        ResponseEntity<String> responseEntity = restTemplateService.exchange(checkUrl,HttpMethod.GET,stringEntity,String.class);
        HttpStatus statusCode = responseEntity.getStatusCode();
        assertEquals(statusCode,HttpStatus.OK);
    }

    @Test
    public void buildDhcpJobUrlTest(){
        String assetId = "ASSET00439450";
        String rackId = "LVS:LVS01:01-420:02:06";
        String dhcpCheckUrl="";
        Entity asset = StateServer.getInstance().asset(rackId, assetId, StateServer.SOURCE.DEFAULT).getSingle();

        String assetMac = asset.contains(StateConstants.ETHMAC)?asset.get(StateConstants.ETHMAC):"";
        String fqdn = asset.contains(StateConstants.FQDN)?asset.get(StateConstants.FQDN):"";
        if(StringUtils.isNotBlank(assetMac)&&StringUtils.isNotBlank(fqdn)&&StringUtils.isNotBlank(rackId)) {
            String az = rackId.substring(0, 3);
            if (StringUtils.isNotBlank(az)) {
                assetMac = assetMac.replace(":", "").toLowerCase();
                az = az.toLowerCase();
                dhcpCheckUrl = "https://dhcp.vip." + az + ".ebay.com/hooks/mac" + assetMac + ".reported";
            }
        }
        assertEquals(dhcpCheckUrl, "https://dhcp.vip.lvs.ebay.com/hooks/mac008cfaf1aee0.reported");

    }


    @Test
    public void checkResultParsingFailedTriggerTest() {
        String result = "{" +
                "\"registerAssetResponse\": {" +
                "\"ack\": \"Failure\"," +
                "\"service\": \"Reparo\"," +
                "\"errorMessage\": {" +
                "\"error\": {" +
                "\"errorId\": \"999999\"," +
                "\"domain\": \"Reparo\"," +
                "\"subdomain\": \"Scheduler\"," +
                "\"severity\": \"Error\"," +
                "\"category\": \"System\"," +
                "\"message\": \"Failed scheduling register asset: Target ASSET00439450 has a running job: 2018-07-11|BurninJob.8c80efe51640a9c410c008b6ffffffe1|reparo\"," +
                "\"exceptionId\": \"ServiceException\"" +
                "}" +
                "}," +
                "\"version\": \"1.0.0\"," +
                "\"timestamp\": 1531366089605" +
                "}" +
                "}";

        JSONObject jsonBody = JacksonUtil.readValue(result,JSONObject.class);
        assertNotNull(jsonBody);
        String timeStamp = jsonBody.getJSONObject("registerAssetResponse").getString("timestamp");
        String jobTime = getGMTTimeFromTimestamp(timeStamp);
        assertEquals(jobTime,"2018-07-12-03-28");

    }

    @Test
    public void checkResultParsingSucceedTriggerTest(){
        String result = "{\n" +
                "  \"registerAssetResponse\": {\n" +
                "    \"ack\": \"Success\",\n" +
                "    \"service\": \"Reparo\",\n" +
                "    \"version\": \"1.0.0\",\n" +
                "    \"timestamp\": 1531322785132,\n" +
                "    \"jobStatus\": {\n" +
                "      \"jobId\": {\n" +
                "        \"id\": \"2018-07-11|RegisterAssetJob.89f35d181640ab1355e3855bfffffdee|reparo\"\n" +
                "      },\n" +
                "      \"name\": \"2018-07-11|RegisterAssetJob.89f35d181640ab1355e3855bfffffdee|reparo\",\n" +
                "      \"created\": null,\n" +
                "      \"owner\": \"_FOREMAN_HOOKS\",\n" +
                "      \"executionStatus\": \"SCHEDULED\",\n" +
                "      \"percentComplete\": 0,\n" +
                "      \"result\": null,\n" +
                "      \"correlationId\": null,\n" +
                "      \"statusLevel\": \"JOB\"\n" +
                "    }\n" +
                "  }\n" +
                "}";
        JSONObject jsonBody = JacksonUtil.readValue(result,JSONObject.class);
        assertNotNull(jsonBody);
        String timeStamp = jsonBody.getJSONObject("registerAssetResponse").getString("timestamp");
        String jobTime = getGMTTimeFromTimestamp(timeStamp);
        assertEquals(jobTime,"2018-07-11-15-26");
    }

    private String getGMTTimeFromTimestamp(String timestamp){
        try{
            Long timeStampLong = Long.parseLong(timestamp);
            Date date = new Date();
            date.setTime(timeStampLong);
            DateFormat df = new SimpleDateFormat("yyyy-MM-dd-HH-mm");
            df.setTimeZone(TimeZone.getTimeZone("GMT"));
            return df.format(date);
        }catch(NumberFormatException e){
            return null;
        }
    }

}
