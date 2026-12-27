package com.ebay.cloud.reparo.jobs.tasks;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import javax.jms.*;
import org.apache.activemq.ActiveMQConnection;
import org.apache.activemq.ActiveMQConnectionFactory;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.content.editor.StringUtils;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class ProdVMAdminStatusTask {
	
	public String adminstatus = null;
    public ProdVMAdminStatusTask(String status){
    	adminstatus = status;
	}

    private final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ProdVMAdminStatus", "AdminStatus change to "+ adminstatus + " for prod vms");

    public Entity describe() {
        return DescribeUtils.describeStage("ProdVMAdminStatusTask", 
            Entity.CMS_SERVICE, "Reset the admin status to "+ adminstatus + " for all prod VMs");
    }

	public boolean execute(JobContext ctx) throws Exception {

		if (ctx != null) {
			ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
			return false;
		}
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PROD_VM_ADMINSTATUS);
			ctx.setResult(jsonResult);

			List<String> faultyVMsCopy = new ArrayList<String>();
			if (jsonResult.containsKey(JobConstants.FAULTY_VMS)) {
				@SuppressWarnings("unchecked")
				List<String> faultyVMs = (List<String>) jsonResult.get(JobConstants.FAULTY_VMS);
				faultyVMsCopy = faultyVMs;
			}

			/*
			// if the job is resumed after VALIDATE_VM_PING stage, and manual intervention
			// brought the VMs up, those VMs should be removed from the faultyVMsCopy list
			if (!faultyVMsCopy.isEmpty() && faultyVMsCopy.size() > 0) {
				Iterator<String> iter = faultyVMsCopy.iterator();
				while (iter.hasNext()) {
					if (NetworkUtil.ping(iter.next(), 1)) {
						iter.remove();
					}
				}
			}
			jsonResult.put(JobConstants.FAULTY_VMS, faultyVMsCopy);
			ctx.setResult(jsonResult);
			*/

			List<String> amqSent = new ArrayList<String>();
			List<String> secSent = new ArrayList<String>();
			boolean disable = false;
			if (StringUtils.equals(adminstatus, "SACHECK")) {
				disable = true;
			} else if (StringUtils.equals(adminstatus, "NORMAL")) {
				disable = false;
			}
			
			//Send Alerta Notification to start DB services
			if (jsonResult.containsKey(JobConstants.CASSANDRA_VMS) && !disable) {
				@SuppressWarnings("unchecked")
				List<String> cassandraVms = (List<String>) jsonResult.get(JobConstants.CASSANDRA_VMS);
				for (String vm : cassandraVms) {
					String[] evm = vm.split("/");
					if (!faultyVMsCopy.contains(evm[0])) {
						if (ProctorManager.getInstance().postAlertaMsg(evm[1], "Please start Cassandra services")) {
							secSent.add(evm[1]);
						}
					}
				}
			}
			if (!secSent.isEmpty() && secSent.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified SEC through Alerta to start services for Cassandra VMs: " + secSent);
			}
			
			//Disable/Enable Montage alerts for DB VMs
			if (jsonResult.containsKey(JobConstants.DB_VMS)) {
				@SuppressWarnings("unchecked")
				List<String> dbVms = (List<String>) jsonResult.get(JobConstants.DB_VMS);
				if (!disable) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Waiting 10min for the services to start, before enabling the alerts in Montage for DB VMs");
					Thread.sleep(PaasContext.getIntProperty("db.vms.enable.alerts.delay", 600) * 1000);
				}
				for (String vm : dbVms) {
					String[] evm = vm.split("/");
					if (!faultyVMsCopy.contains(evm[0])) {
						if (postMsgOnAmq(evm[1], ctx, disable)) {
							amqSent.add(evm[1]);
						}
					}
				}
			}
			if (!amqSent.isEmpty() && amqSent.size() > 0) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Published message on AMQ to " + (disable ? "disable" : "enable") + " alerts in Montage for DB VMs: " + amqSent);
			}

			if (jsonResult.containsKey(JobConstants.ADMINSTATUS_MAP)) {
				Gson gson = new Gson();
				Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
				HashMap<String, String> adminStatusMap = gson.fromJson(jsonResult.getString(JobConstants.ADMINSTATUS_MAP), hmType);
				HashMap<String, String> faultyMap = new HashMap<String, String>();
				if (jsonResult.containsKey(JobConstants.SKIP_ENABLE)) {
					faultyMap = gson.fromJson(jsonResult.getString(JobConstants.SKIP_ENABLE), hmType);
				}
				List<String> notSacheck = new ArrayList<String>();
				for (Map.Entry<String, String> entry : adminStatusMap.entrySet()) {
					String ip = entry.getKey();
					String value = entry.getValue();
					if (!faultyVMsCopy.contains(ip) && !StringUtils.equals("SACHECK", value)
							&& !StringUtils.equals("BRCHECK", value) && !StringUtils.equals("FLEXCHECK", value)) {
						if (StringUtils.equals(adminstatus, "NORMAL") && faultyMap.containsKey(ip)) {
							continue;
						}
						StateUpdate.setAdminstatus(ip, adminstatus, ctx.getJobStateData().getOwner(), "HV maintenance in progress");
						notSacheck.add(ip);
					}
				}
				if (!notSacheck.isEmpty() && notSacheck.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Admin status change to " + adminstatus + " succeeded for VMs: " + notSacheck.toString());
				} else {
					if (StringUtils.equals(adminstatus, "SACHECK")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "All the VMs were in SACHECK/BRCHECK before maintenance. Skipping admin status change to "
								+ adminstatus);
					} else if (StringUtils.equals(adminstatus, "NORMAL")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "The VMs are faulty now or all the VMs were in SACHECK/BRCHECK before maintenance. Skipping admin status change to "
								+ adminstatus);
					}
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "There are no VMs on this HV to change their admin status to " + adminstatus);
			}
			return true;
		} catch (Exception ex) {
			String status = "Admin status change for VMs failed";
			LOG.ERROR(this, ex, status);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private boolean postMsgOnAmq(String fqdn, JobContext ctx, boolean disable) {
		
		String url = PaasContext.getProperty("montage.url", "tcp://localhost:61616");
		try {
			JSONObject request = new JSONObject();
			request.put("Comments", "zone:intl,expiresafter:" + PaasContext.getIntProperty("montage.alert.suppress.expiration", 1200));
			request.put("Status", "Success");
			request.put("User", ctx.getJobStateData().getOwner());
			request.put("MOClass", "ODB::Node::Server");
			request.put("BusType", "WORKFLOW");
			if (disable) {
				request.put("StepName", "disablealert");
			} else {
				request.put("StepName", "enablealert");
			}
			Date date = new Date();
			SimpleDateFormat dateFormat = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss z");
			String formattedDate = dateFormat.format(date);
			request.put("CurrentTimestamp", formattedDate);
			request.put("RequestResponse", "RES");
			request.put("StepEvent", "Complete Step");
			request.put("MOName", fqdn);
			request.put("Message", "Hypervisor hosting this DB VM is undergoing maintenance");
			request.put("EventType", "Maintenance");
			request.put("Client", "Reparo");
			request.put("sessionid", ctx.getJobId().toString());
			request.put("Description", "Hypervisor hosting this DB VM is undergoing maintenance");

			JSONObject msg = new JSONObject();
			msg.put("WorkflowMessage", request);
			
			ConnectionFactory connectionFactory = new ActiveMQConnectionFactory(url);
			Connection connection = connectionFactory.createConnection(PaasContext.getProperty("montage.alert.suppress.username", "amquser"), PaasContext.getProperty("montage.alert.suppress.password", "toolsamq"));
			connection.start();
			
			Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
			Topic topic = session.createTopic(PaasContext.getProperty("montage.alert.suppress.topic", "VirtualTopic.Tools.WorkFlowTopicResponse"));
			MessageProducer producer = session.createProducer(topic);
			producer.setDeliveryMode(DeliveryMode.PERSISTENT);
			
			TextMessage message = session.createTextMessage();
			message.setText(msg.toString());
			producer.send(message);
			session.close();
			connection.close();
			
			LOG.INFO(this, "Published message on AMQ to "+ (disable? "disable" : "enable") + " alert in Montage for DB VM: " + fqdn);
			return true;

		} catch (JMSException e) {
			LOG.ERROR(this, e, "Exception posting msg on Active MQ for DB VM: " + fqdn);
			return false;
		}
	}

}
