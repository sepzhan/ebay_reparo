package unit.com.ebay.cloud.reparo.salt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import unit.com.ebay.cloud.reparo.stateserver.StateServerTest;

public class SaltManagerTest {

    @Before
    public void init() throws Exception {
        LOG.DEBUG(StateServerTest.class, "Walk into SaltManagerTest.init()");
        System.setProperty("https.protocols","TLSv1,TLSv1.1,TLSv1.2");
        PaasContextInit.init();
        LOG.DEBUG(StateServerTest.class, "Leave SaltManagerTest.init()");

        StateServer stateServer = Mockito.spy(new StateServer());
        StateServer.setInstance(stateServer);
        SaltManager saltManager = Mockito.spy(new SaltManager());
        SaltManager.setInstance(saltManager);
    }

    @Test
    @Ignore
    public void rnoAssetMinosPingTest(){
        String assetId = "ASSET00500312";
        Map<String,Boolean> checkResult = SaltManager.getInstance().checkMinosStatusbyAssetId(assetId);
        assertNotNull(checkResult);
        assertTrue(checkResult.size()>0);
        assertTrue(checkResult.containsKey(assetId));
        System.out.println("Minos status is : "+checkResult.get(assetId));
    }

    @Test
    @Ignore
    public void phxAssetMinosPingTest(){
        String assetId = "ASSET00344660";
        Map<String,Boolean> checkResult = SaltManager.getInstance().checkMinosStatusbyAssetId(assetId);
        assertNotNull(checkResult);
        assertTrue(checkResult.size()>0);
        assertTrue(checkResult.containsKey(assetId));
        System.out.println("Minos status is : "+checkResult.get(assetId));
    }

    @Test
    @Ignore
    public void lvsAssetMinosPingTest(){
        String assetId = "ASSET00434945";
        Map<String,Boolean> checkResult = SaltManager.getInstance().checkMinosStatusbyAssetId(assetId);
        assertNotNull(checkResult);
        assertTrue(checkResult.size()>0);
        assertTrue(checkResult.containsKey(assetId));
        System.out.println("Minos status is : "+checkResult.get(assetId));
    }

    @Test
    @Ignore
    public void slcAssetMinosPingTest(){
        String assetId = "ASSET00513229";
        Map<String,Boolean> checkResult = SaltManager.getInstance().checkMinosStatusbyAssetId(assetId);
        assertNotNull(checkResult);
        assertTrue(checkResult.size()>0);
        assertTrue(checkResult.containsKey(assetId));
        System.out.println("Minos status is : "+checkResult.get(assetId));
    }

    @Test
    @Ignore
    public void rnoAssetMinosScrubTest() throws Exception {
        String assetId = "ASSET00489059";
        String scrubResult = SaltManager.getInstance().scrub(assetId,"EBY0928171403");
        System.out.println(scrubResult);
    }

    @Test
    @Ignore
    public void phxAssetMinosScrubTest() throws Exception {
        String assetId = "ASSET00479541";
        String scrubResult = SaltManager.getInstance().scrub(assetId,"JW7QVX1");
        System.out.println(scrubResult);
    }

    @Test
    @Ignore
    public void slcAssetMinosScrubTest() throws Exception {
        String assetId = "ASSET00482462";
        String scrubResult = SaltManager.getInstance().scrub(assetId,"EBY1215171582");
        System.out.println(scrubResult);
    }

    @Test
    @Ignore
    public void lvsAssetMinosScrubTest() throws Exception {
        String assetId = "ASSET00523661";
        String scrubResult = SaltManager.getInstance().scrub(assetId,"EBY1213171417");
        System.out.println(scrubResult);
    }


    @Test
    @Ignore
    public void rnoAssetRunLocalTest() throws Exception {
        String assetId = "ASSET00489059";
        String localJob = SaltManager.getInstance().runLocalJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertEquals("Chassis Power is on",localJob);
        }else{
            assertTrue(StringUtils.isBlank(localJob));
        }
    }
    @Test
    @Ignore
    public void phxAssetRunLocalTest() throws Exception {
        String assetId = "ASSET00415919";
        String localJob = SaltManager.getInstance().runLocalJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertEquals("Chassis Power is on",localJob);
        }else{
            assertTrue(StringUtils.isBlank(localJob));
        }
    }
    @Test
    @Ignore
    public void slcAssetRunLocalTest() throws Exception {
        String assetId = "ASSET00482462";
        String localJob = SaltManager.getInstance().runLocalJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertEquals("Chassis Power is on",localJob);
        }else{
            assertTrue(StringUtils.isBlank(localJob));
        }
    }
    @Test
    @Ignore
    public void lvsAssetRunLocalTest() throws Exception {
        String assetId = "ASSET00523661";
        String localJob = SaltManager.getInstance().runLocalJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertEquals("Chassis Power is on",localJob);
        }else{
            assertTrue(StringUtils.isBlank(localJob));
        }
    }


    @Test
    @Ignore
    public void rnoAssetRunLocalAsyncTest() throws Exception {
        String assetId = "ASSET00489059";
        String localJobId = SaltManager.getInstance().runLocalAsyncJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertTrue(StringUtils.isNotBlank(localJobId));
        }else{
            assertTrue(StringUtils.isBlank(localJobId));
        }
    }
    @Test
    @Ignore
    public void phxAssetRunLocalAsyncTest() throws Exception {
        String assetId = "ASSET00484878";
        String localJobId = SaltManager.getInstance().runLocalAsyncJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertTrue(StringUtils.isNotBlank(localJobId));
        }else{
            assertTrue(StringUtils.isBlank(localJobId));
        }
    }
    @Test
    @Ignore
    public void slcAssetRunLocalAsyncTest() throws Exception {
        String assetId = "ASSET00482462";
        String localJobId = SaltManager.getInstance().runLocalAsyncJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertTrue(StringUtils.isNotBlank(localJobId));
        }else{
            assertTrue(StringUtils.isBlank(localJobId));
        }
    }
    @Test
    @Ignore
    public void lvsAssetRunLocalAsyncTest() throws Exception {
        String assetId = "ASSET00523661";
        String localJobId = SaltManager.getInstance().runLocalAsyncJob(assetId,"ipmitool","power status");
        if(miniosOnline(assetId)){
            assertTrue(StringUtils.isNotBlank(localJobId));
        }else{
            assertTrue(StringUtils.isBlank(localJobId));
        }
    }


    @Test
    @Ignore
    public void rnoAssetRunRemoteDownLoadTest() throws Exception {
        String assetId = "ASSET00489059";
        String result = SaltManager.getInstance().runRemoteDownloadJob(assetId,"firmware_upgrade.sh");
        System.out.println(result);

    }
    @Test
    @Ignore
    public void phxAssetRunRemoteDownLoadTest()throws Exception{
        String assetId = "ASSET00479541";
        String result = SaltManager.getInstance().runRemoteDownloadJob(assetId,"firmware_upgrade.sh");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void slcAssetRunRemoteDownLoadTest()throws Exception{
        String assetId = "ASSET00482462";
        String result = SaltManager.getInstance().runRemoteDownloadJob(assetId,"firmware_upgrade.sh");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void lvsAssetRunRemoteDownLoadTest()throws Exception{
        String assetId = "ASSET00523661";
        String result = SaltManager.getInstance().runRemoteDownloadJob(assetId,"firmware_upgrade.sh");
        System.out.println(result);
    }

    @Test
    @Ignore
    public void rnoAssetRunUrlDownLoadTest() throws Exception {
        String assetId = "ASSET00489059";
        String result = SaltManager.getInstance().runUrlDownloadJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void phxAssetRunUrlDownLoadTest() throws Exception {
        String assetId = "ASSET00479541";
        String result = SaltManager.getInstance().runUrlDownloadJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void slcAssetRunUrlDownLoadTest() throws Exception {
        String assetId = "ASSET00482462";
        String result = SaltManager.getInstance().runUrlDownloadJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void lvsAssetRunUrlDownLoadTest() throws Exception {
        String assetId = "ASSET00523661";
        String result = SaltManager.getInstance().runUrlDownloadJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void rnoAssetRunUrlJobTest() throws Exception {
        String assetId = "ASSET00489059";
        String result = SaltManager.getInstance().runUrlJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void phxAssetRunUrlJobTest() throws Exception {
        String assetId = "ASSET00479541";
        String result = SaltManager.getInstance().runUrlJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void slcAssetRunUrlJobTest() throws Exception {
        String assetId = "ASSET00482462";
        String result = SaltManager.getInstance().runUrlJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void lvsAssetRunUrlJobTest() throws Exception {
        String assetId = "ASSET00523661";
        String result = SaltManager.getInstance().runUrlJob(assetId,"http://installsvc.vip.ebay.com/scripts/test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void rnoAssetRunRemoteJobTest() throws Exception {
        String assetId = "ASSET00489059";
        String result = SaltManager.getInstance().runRemoteJob(assetId,"test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void phxAssetRunRemoteJobTest() throws Exception {
        String assetId = "ASSET00479541";
        String result = SaltManager.getInstance().runRemoteJob(assetId,"test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void slcAssetRunRemoteJobTest() throws Exception {
        String assetId = "ASSET00482462";
        String result = SaltManager.getInstance().runRemoteJob(assetId,"test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }
    @Test
    @Ignore
    public void lvsAssetRunRemoteJobTest() throws Exception {
        String assetId = "ASSET00523661";
        String result = SaltManager.getInstance().runRemoteJob(assetId,"test.sh","test1 arg2 toto titi tata");
        System.out.println(result);
    }

    @Test
    @Ignore
    public void phxAssetRunMiniosSalt() throws Exception {
        String assetId = "ASSET00479541";
        String result = SaltManager.getInstance().miniosSalt(assetId,"local","ipmitool","power status");
        System.out.println(result);
    }

    @Test
    @Ignore
    public void assetRunWgetThenLocalAsyncJob() throws Exception{
        String assetId = "ASSET00479541";
        SaltManager.getInstance().miniosSalt(assetId,"url_download","http://installsvc.vip.ebay.com/scripts/test.sh","");
        String jobid = SaltManager.getInstance().miniosSalt(assetId,"local_async","test.sh","test1 arg2 toto titi tata");
        if(miniosOnline(assetId)){
            String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async_get",jobid,"log");
            System.out.println(jobResult);
        }else{
            assertTrue(StringUtils.isBlank(jobid));
        }
    }

    @Test
    @Ignore
    public void assetRunWgetThenExtractExitCode() throws Exception{
        String assetId = "ASSET00479541";
        SaltManager.getInstance().miniosSalt(assetId,"url_download","http://installsvc.vip.ebay.com/scripts/test.sh","");
        String jobid = SaltManager.getInstance().miniosSalt(assetId,"local_async","test.sh","test1 arg2 toto titi tata");
        if(miniosOnline(assetId)){
            String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async_get",jobid,"exitcode");
            System.out.println(jobResult);
        }else{
            assertTrue(StringUtils.isBlank(jobid));
        }

    }

    @Test
    @Ignore
    public void assetRunRemoteDownloadThenExtractExitCode() throws Exception{
        String assetId = "ASSET00479541";
        SaltManager.getInstance().miniosSalt(assetId,"remote_download","test.sh","");
        String jobid = SaltManager.getInstance().miniosSalt(assetId,"local_async","test.sh","test1 arg2 toto titi tata");
        if(miniosOnline(assetId)){
            String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async_get",jobid,"exitcode");
            System.out.println(jobResult);
        }else{
            assertTrue(StringUtils.isBlank(jobid));
        }
    }

    @Test
    @Ignore
    public void assetRunRemoteDownloadThenExtractLog() throws Exception{
        String assetId = "ASSET00479541";
        SaltManager.getInstance().miniosSalt(assetId,"remote_download","test.sh","");
        String jobid = SaltManager.getInstance().miniosSalt(assetId,"local_async","test.sh","test1 arg2 toto titi tata");
        if(miniosOnline(assetId)){
            String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async_get",jobid,"log");
            System.out.println(jobResult);
        }else{
            assertTrue(StringUtils.isBlank(jobid));
        }
    }

    @Test
    public void assetRunGitCloneThenExecute() throws Exception{
        String assetId = "ASSET00484878";
        String gitClone = SaltManager.getInstance().miniosSalt(assetId,"local","git_clone.sh","gitclone https://git.vip.ebay.com/jiwyan master utils");
        System.out.println(gitClone);
        String jobid = SaltManager.getInstance().miniosSalt(assetId,"local_async","./utils/test.sh","");
        System.out.println(jobid);
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async_get",jobid,"log");
        System.out.println(jobResult);
    }

    @Test
    @Ignore
    public void assetRunBurningTest() throws Exception {
        String assetId = "ASSET00346719";
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"remote","bonnie_test.sh","start 80");
        System.out.println(jobResult);
    }

    @Test
    @Ignore
    public void assetRunBurningCheckAllTest() throws Exception {
        String assetId = "ASSET00346719";
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"remote","bonnie_test.sh","check_all");
        System.out.println(jobResult);
    }
    @Test
    @Ignore
    public void assetRunBurningTestStop() throws Exception{
        String assetId = "ASSET00346719";
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"remote","bonnie_test.sh","stop");
        System.out.println(jobResult);
    }

    @Test
    @Ignore
    public void assetBmcReset() throws Exception {
        String assetId = "ASSET00266141";
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local","ipmitool", "bmc reset cold");
        System.out.println(jobResult);
    }

    @Test
    @Ignore
    public void assetHWValidationCheckStart() throws Exception {
        String assetId = "ASSET00266141";
        String gitClone = SaltManager.getInstance().miniosSalt(assetId,"local","git_clone.sh","gitclone https://git.vip.ebay.com/dxiaoyun master hw-diag");
        System.out.println(gitClone);
        System.out.println("git clone finished");
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async","./hw-diag/hw-diag.sh", "run");
        System.out.println(jobResult);
    }

    @Test
    @Ignore
    public void assetHWValidationCheckStatus() throws Exception {
        String assetId = "ASSET00266141";
        String jobid = "33736";
        String jobResult = SaltManager.getInstance().miniosSalt(assetId,"local_async_get",jobid,"log");
        System.out.println(jobResult);
    }


    @Test
    @Ignore
    public void testFlaskJobIdPattern(){
       assertTrue("38fef721-6f71-4ce1-a96c-e23d8ec05442".matches("([a-zA-Z0-9])+-([a-zA-Z0-9])+-([a-zA-Z0-9])+-([a-zA-Z0-9])+-([a-zA-Z0-9])+"));
    }


    private boolean miniosOnline(String assetId){
        Map<String,Boolean> checkResult = SaltManager.getInstance().checkMinosStatusbyAssetId(assetId);
        return checkResult.get(assetId);
    }
}
