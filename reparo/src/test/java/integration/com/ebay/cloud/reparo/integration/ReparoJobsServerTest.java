package integration.com.ebay.cloud.reparo.integration;

import java.util.logging.Logger;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.net.NetDbManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;
//上传至server
//1- local_initializing --> initializing
//2- CommonFunction.addPre
public class ReparoJobsServerTest {
	private static String note = "[ReparoJobsServerTest]";
	public static void main(String[] args) throws Exception {
		//initial
		//local_initializing();
		String initialFoler = "";
		if(args.length>0) {
			initialFoler = args[0];
		}
				
			
		initializing(initialFoler);
		if(args.length>1) {
			CommonFunction.addPre = args[1];
		}
		if(args.length>2) {
			CommonFunction.token = args[2];
		}
		//"ASSET00440450", "SLC:SLC02:02-314:06:16"
		String regAssetId = "";
		String regRackId = "";
		if(args.length>3) {
			regAssetId = args[3];
		}
		if(args.length>4) {
			regRackId = args[4];
		}
		boolean mark = true;
		CustomHttpClient client = null;
		String name = null;
		String rackid = null;
		int testCount = 0;
		TrackLogger trackLogger = TrackLOG.TrackLogger();
		
		while(mark && testCount++ < 3) {//

			trackLogger.track(ReparoJobsServerTest.class, "-", "testCount is" + testCount);
			System.out.println(note + "testCount is : " + testCount);

			client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);
			CommonFunction.select(client);
			name = CommonFunction.name;
			rackid = CommonFunction.rackid;
			
			trackLogger.track(ReparoJobsServerTest.class, "------", "[---FixAssetJobTest start---]");
			System.out.println(note + "[---FixAssetJobTest start---]");
			boolean flag = FixAssetJobTest.run(name, rackid, client);
			if(flag == true) mark = false; 
			trackLogger.track(ReparoJobsServerTest.class, "------", "[---FixAssetJobTest stop---]");
			System.out.println(note + "[---FixAssetJobTest stop---]");

		}
		trackLogger.track(ReparoJobsServerTest.class, "------","[---RegisterAssetJobTest start---]");
		System.out.println(note + "[---RegisterAssetJobTest start---]");
		RegisterAssetJobTest.run(name, rackid, client);
		trackLogger.track(ReparoJobsServerTest.class, "------","[---RegisterAssetJobTest end---]");
		System.out.println(note + "[---RegisterAssetJobTest end---]");

		
		trackLogger.track(ReparoJobsServerTest.class, "------","[---DiagnosticsJobTest start---]");
		System.out.println(note + "[---DiagnosticsJobTest start---]");
		DiagnosticsJobTest.run(name, rackid, client);
		trackLogger.track(ReparoJobsServerTest.class, "------","[---DiagnosticsJobTest stop---]");
		System.out.println(note + "[---DiagnosticsJobTest stop---]");

		VisitPage.run(CommonFunction.addPre + "/console/index.jsp?action=runNow&job=TicketsShark");
		
		trackLogger.track(UnbootstrapAssetTest.class, "------","[---UnbootstrapAssetTest start---]");
		System.out.println(note + "[---UnbootstrapAssetTest start---]");
		UnbootstrapAssetTest.run(regAssetId, regRackId, client);
		trackLogger.track(UnbootstrapAssetTest.class, "------","[---UnbootstrapAssetTest stop---]");
		System.out.println(note + "[---UnbootstrapAssetTest stop---]");
		
		trackLogger.track(BootstrapAssetTest.class, "------","[---BootstrapAssetTest start---]");
		System.out.println(note + "[---BootstrapAssetTest start---]");
		BootstrapAssetTest.run(regAssetId, regRackId, client);
		trackLogger.track(BootstrapAssetTest.class, "------","[---BootstrapAssetTest stop---]");
		System.out.println(note + "[---BootstrapAssetTest stop---]");


		System.exit(0);
	}
	public static void initializing(String folder) throws Exception {//server
		System.setProperty("ctx.environment", "prod");
		//PaasContext.init("F:\\workspace_reparo\\.metadata\\.plugins\\org.eclipse.wst.server.core\\tmp0\\wtpwebapps\\reparo\\");
		PaasContext.init(folder);
		StateServer.setInstance(new StateServer());
		AuthManager.setInstance(new AuthManager());
		DBManager.setInstance(new DBManager());
		NetDbManager.setInstance(new NetDbManager());
		SKUManager.setInstance(new SKUManager());
		SaltManager.setInstance(new SaltManager());
		PaasManager.setInstance(new PaasManager());
	}
}
