package com.ebay.cloud.reparo.onboarding;

import com.ebay.cloud.reparo.util.DateUtil;

public class OnboardingRackDetail {
	private String rr_label;
	private String data_center;
	private String rack_id;
	private String rqsvr_id;
	private String site_receive_id;
	private String site_planvsinstall_id;
	private String lgsrv_id;
	private String rqsvr_open_time;
	private String rqsvr_lastupdate_time;
	private String rqsvr_status;
	private String site_receive_open_time;
	private String site_receive_lastupdate_time;
	private String site_receive_status;
	private String site_planvsinstall_open_time;
	private String site_planvsinstall_lastupdate_time;
	private String site_planvsinstall_status;
	private String lgsrv_open_time;
	private String lgsrv_lastupdate_time;
	private String lgsrv_status;
	private float site_receive_duration = -1;
	private float site_planvsinstall_duration = -1;
	private float lgsrv_duration = -1;
	private float rqsvr_duration = -1;
	private int validaterack_job_count = 0;
	private float validaterack_job_success_rate = -1;
	private String validaterack_job_first_start_time;
	private String validaterack_job_last_start_time;
	private float validaterack_job_duration = -1;
	private int bootstrap_job_count = 0;
	private float bootstrap_job_success_rate = -1;
	private String bootstrap_job_first_start_time;
	private String bootstrap_job_last_start_time;
	private float bootstrap_job_duration = -1;
	private String sasrv_start_time;
	private String sasrv_lastupdate_time;
	private float sasrv_duration = -1;
	private String sasrv_id_list;
	private String sasrv_status_list;
	private String overall_status;
	private String last_message;
	private String configtor_error;
	private OnboardingRackDetailMgmt mgmtDetail;
	private OnboardingRackDetailTraffic trafficDetail;
	private String rack_arrive_time;
	private float preconfig_duration_after_receive = -1;
	private float precabling_duration_after_receive = -1;
	private float scanmoveinstall_duration_after_receive = -1;
	private float planvsinstall_duration_after_receive = -1;
	private float configtor_duration_after_receive = -1;
	private float validaterack_duration_after_receive = -1;
	private float bootstrap_duration_after_receive = -1;
	private float onboarding_duration_after_receive = -1;
	private String alert_stage;
	private String oosla_reason;
	private String oosla_ticket;
	private String oosla_status;
	private int oosla_excuse;
	private int excuse_precfg_oosla;
	private int excuse_precab_oosla;
	private int excuse_smi_oosla;
	private int excuse_pvsi_oosla;
	private int excuse_configtor_oosla;
	private int excuse_validaterack_oosla;
	private int excuse_bootstrap_oosla;
	
	private String excuse_precfg_label;
	private String excuse_precab_label;
	private String excuse_smi_label;
	private String excuse_pvsi_label;
	private String excuse_configtor_label;
	private String excuse_validaterack_label;
	private String excuse_bootstrap_label;
	
	

	

	public String getExcuse_precfg_label() {
		return excuse_precfg_label;
	}



	public void setExcuse_precfg_label(String excuse_precfg_label) {
		this.excuse_precfg_label = excuse_precfg_label;
	}



	public String getExcuse_precab_label() {
		return excuse_precab_label;
	}



	public void setExcuse_precab_label(String excuse_precab_label) {
		this.excuse_precab_label = excuse_precab_label;
	}



	public String getExcuse_smi_label() {
		return excuse_smi_label;
	}



	public void setExcuse_smi_label(String excuse_smi_label) {
		this.excuse_smi_label = excuse_smi_label;
	}



	public String getExcuse_pvsi_label() {
		return excuse_pvsi_label;
	}



	public void setExcuse_pvsi_label(String excuse_pvsi_label) {
		this.excuse_pvsi_label = excuse_pvsi_label;
	}



	public String getExcuse_configtor_label() {
		return excuse_configtor_label;
	}



	public void setExcuse_configtor_label(String excuse_configtor_label) {
		this.excuse_configtor_label = excuse_configtor_label;
	}



	public String getExcuse_validaterack_label() {
		return excuse_validaterack_label;
	}



	public void setExcuse_validaterack_label(String excuse_validaterack_label) {
		this.excuse_validaterack_label = excuse_validaterack_label;
	}



	public String getExcuse_bootstrap_label() {
		return excuse_bootstrap_label;
	}



	public void setExcuse_bootstrap_label(String excuse_bootstrap_label) {
		this.excuse_bootstrap_label = excuse_bootstrap_label;
	}



	public int getExcuse_precfg_oosla() {
		return excuse_precfg_oosla;
	}



	public void setExcuse_precfg_oosla(int excuse_precfg_oosla) {
		this.excuse_precfg_oosla = excuse_precfg_oosla;
	}



	public int getExcuse_precab_oosla() {
		return excuse_precab_oosla;
	}



	public void setExcuse_precab_oosla(int excuse_precab_oosla) {
		this.excuse_precab_oosla = excuse_precab_oosla;
	}



	public int getExcuse_smi_oosla() {
		return excuse_smi_oosla;
	}



	public void setExcuse_smi_oosla(int excuse_smi_oosla) {
		this.excuse_smi_oosla = excuse_smi_oosla;
	}



	public int getExcuse_pvsi_oosla() {
		return excuse_pvsi_oosla;
	}



	public void setExcuse_pvsi_oosla(int excuse_pvsi_oosla) {
		this.excuse_pvsi_oosla = excuse_pvsi_oosla;
	}



	public int getExcuse_configtor_oosla() {
		return excuse_configtor_oosla;
	}



	public void setExcuse_configtor_oosla(int excuse_configtor_oosla) {
		this.excuse_configtor_oosla = excuse_configtor_oosla;
	}



	public int getExcuse_validaterack_oosla() {
		return excuse_validaterack_oosla;
	}



	public void setExcuse_validaterack_oosla(int excuse_validaterack_oosla) {
		this.excuse_validaterack_oosla = excuse_validaterack_oosla;
	}



	public int getExcuse_bootstrap_oosla() {
		return excuse_bootstrap_oosla;
	}



	public void setExcuse_bootstrap_oosla(int excuse_bootstrap_oosla) {
		this.excuse_bootstrap_oosla = excuse_bootstrap_oosla;
	}



	public int getOosla_excuse() {
		return oosla_excuse;
	}



	public void setOosla_excuse(int oosla_excuse) {
		this.oosla_excuse = oosla_excuse;
	}



	public String getOosla_status() {
		return oosla_status;
	}



	public void setOosla_status(String oosla_status) {
		this.oosla_status = oosla_status;
	}



	public String getOosla_ticket() {
		return oosla_ticket;
	}



	public void setOosla_ticket(String oosla_ticket) {
		this.oosla_ticket = oosla_ticket;
	}



	public String getOosla_reason() {
		return oosla_reason;
	}



	public void setOosla_reason(String oosla_reason) {
		this.oosla_reason = oosla_reason;
	}



	public String getAlert_stage() {
		return alert_stage;
	}



	public void setAlert_stage(String alert_stage) {
		this.alert_stage = alert_stage;
	}



	public String getConfigtor_error() {
		return configtor_error;
	}



	public void setConfigtor_error(String configtor_error) {
		this.configtor_error = configtor_error;
	}



	public String getSasrv_status_list() {
		return sasrv_status_list;
	}



	public void setSasrv_status_list(String sasrv_status_list) {
		this.sasrv_status_list = sasrv_status_list;
	}



	public String getLast_message() {
		return last_message;
	}



	public void setLast_message(String last_message) {
		this.last_message = last_message;
	}



	public String getRr_label() {
		return rr_label;
	}



	public void setRr_label(String rr_label) {
		this.rr_label = rr_label;
	}



	public String getData_center() {
		return data_center;
	}



	public void setData_center(String data_center) {
		this.data_center = data_center;
	}



	public String getRack_id() {
		return rack_id;
	}



	public void setRack_id(String rack_id) {
		this.rack_id = rack_id;
	}



	public String getRqsvr_id() {
		return rqsvr_id;
	}



	public void setRqsvr_id(String rqsvr_id) {
		this.rqsvr_id = rqsvr_id;
	}



	public String getSite_receive_id() {
		return site_receive_id;
	}



	public void setSite_receive_id(String site_receive_id) {
		this.site_receive_id = site_receive_id;
	}



	public String getSite_planvsinstall_id() {
		return site_planvsinstall_id;
	}



	public void setSite_planvsinstall_id(String site_planvsinstall_id) {
		this.site_planvsinstall_id = site_planvsinstall_id;
	}



	public String getLgsrv_id() {
		return lgsrv_id;
	}



	public void setLgsrv_id(String lgsrv_id) {
		this.lgsrv_id = lgsrv_id;
	}



	public String getRqsvr_open_time() {
		return rqsvr_open_time;
	}



	public void setRqsvr_open_time(String rqsvr_open_time) {
		this.rqsvr_open_time = rqsvr_open_time;
	}



	public String getRqsvr_lastupdate_time() {
		return rqsvr_lastupdate_time;
	}



	public void setRqsvr_lastupdate_time(String rqsvr_lastupdate_time) {
		this.rqsvr_lastupdate_time = rqsvr_lastupdate_time;
	}



	public String getRqsvr_status() {
		return rqsvr_status;
	}



	public void setRqsvr_status(String rqsvr_status) {
		this.rqsvr_status = rqsvr_status;
	}



	public String getSite_receive_open_time() {
		return site_receive_open_time;
	}



	public void setSite_receive_open_time(String site_receive_open_time) {
		this.site_receive_open_time = site_receive_open_time;
	}



	public String getSite_receive_lastupdate_time() {
		return site_receive_lastupdate_time;
	}



	public void setSite_receive_lastupdate_time(String site_receive_lastupdate_time) {
		this.site_receive_lastupdate_time = site_receive_lastupdate_time;
	}



	public String getSite_receive_status() {
		return site_receive_status;
	}



	public void setSite_receive_status(String site_receive_status) {
		this.site_receive_status = site_receive_status;
	}



	public String getSite_planvsinstall_open_time() {
		return site_planvsinstall_open_time;
	}



	public void setSite_planvsinstall_open_time(String site_planvsinstall_open_time) {
		this.site_planvsinstall_open_time = site_planvsinstall_open_time;
	}



	public String getSite_planvsinstall_lastupdate_time() {
		return site_planvsinstall_lastupdate_time;
	}



	public void setSite_planvsinstall_lastupdate_time(
			String site_planvsinstall_lastupdate_time) {
		this.site_planvsinstall_lastupdate_time = site_planvsinstall_lastupdate_time;
	}



	public String getSite_planvsinstall_status() {
		return site_planvsinstall_status;
	}



	public void setSite_planvsinstall_status(String site_planvsinstall_status) {
		this.site_planvsinstall_status = site_planvsinstall_status;
	}



	public String getLgsrv_open_time() {
		return lgsrv_open_time;
	}



	public void setLgsrv_open_time(String lgsrv_open_time) {
		this.lgsrv_open_time = lgsrv_open_time;
	}



	public String getLgsrv_lastupdate_time() {
		return lgsrv_lastupdate_time;
	}



	public void setLgsrv_lastupdate_time(String lgsrv_lastupdate_time) {
		this.lgsrv_lastupdate_time = lgsrv_lastupdate_time;
	}



	public String getLgsrv_status() {
		return lgsrv_status;
	}



	public void setLgsrv_status(String lgsrv_status) {
		this.lgsrv_status = lgsrv_status;
	}



	public float getSite_receive_duration() {
		return site_receive_duration;
	}



	public void setSite_receive_duration(float site_receive_duration) {
		this.site_receive_duration = site_receive_duration;
	}



	public float getSite_planvsinstall_duration() {
		return site_planvsinstall_duration;
	}



	public void setSite_planvsinstall_duration(float site_planvsinstall_duration) {
		this.site_planvsinstall_duration = site_planvsinstall_duration;
	}



	public float getLgsrv_duration() {
		return lgsrv_duration;
	}



	public void setLgsrv_duration(float lgsrv_duration) {
		this.lgsrv_duration = lgsrv_duration;
	}



	public float getRqsvr_duration() {
		return rqsvr_duration;
	}



	public void setRqsvr_duration(float rqsvr_duration) {
		this.rqsvr_duration = rqsvr_duration;
	}



	public int getValidaterack_job_count() {
		return validaterack_job_count;
	}



	public void setValidaterack_job_count(int validaterack_job_count) {
		this.validaterack_job_count = validaterack_job_count;
	}



	public float getValidaterack_job_success_rate() {
		return validaterack_job_success_rate;
	}



	public void setValidaterack_job_success_rate(float validaterack_job_success_rate) {
		this.validaterack_job_success_rate = validaterack_job_success_rate;
	}



	public String getValidaterack_job_first_start_time() {
		return validaterack_job_first_start_time;
	}



	public void setValidaterack_job_first_start_time(
			String validaterack_job_first_start_time) {
		this.validaterack_job_first_start_time = validaterack_job_first_start_time;
	}



	public String getValidaterack_job_last_start_time() {
		return validaterack_job_last_start_time;
	}



	public void setValidaterack_job_last_start_time(
			String validaterack_job_last_start_time) {
		this.validaterack_job_last_start_time = validaterack_job_last_start_time;
	}



	public float getValidaterack_job_duration() {
		return validaterack_job_duration;
	}



	public void setValidaterack_job_duration(float validaterack_job_duration) {
		this.validaterack_job_duration = validaterack_job_duration;
	}



	public int getBootstrap_job_count() {
		return bootstrap_job_count;
	}



	public void setBootstrap_job_count(int bootstrap_job_count) {
		this.bootstrap_job_count = bootstrap_job_count;
	}



	public float getBootstrap_job_success_rate() {
		return bootstrap_job_success_rate;
	}



	public void setBootstrap_job_success_rate(float bootstrap_job_success_rate) {
		this.bootstrap_job_success_rate = bootstrap_job_success_rate;
	}



	public String getBootstrap_job_first_start_time() {
		return bootstrap_job_first_start_time;
	}



	public void setBootstrap_job_first_start_time(
			String bootstrap_job_first_start_time) {
		this.bootstrap_job_first_start_time = bootstrap_job_first_start_time;
	}



	public String getBootstrap_job_last_start_time() {
		return bootstrap_job_last_start_time;
	}



	public void setBootstrap_job_last_start_time(
			String bootstrap_job_last_start_time) {
		this.bootstrap_job_last_start_time = bootstrap_job_last_start_time;
	}



	public float getBootstrap_job_duration() {
		return bootstrap_job_duration;
	}



	public void setBootstrap_job_duration(float bootstrap_job_duration) {
		this.bootstrap_job_duration = bootstrap_job_duration;
	}



	public String getSasrv_start_time() {
		return sasrv_start_time;
	}



	public void setSasrv_start_time(String sasrv_start_time) {
		this.sasrv_start_time = sasrv_start_time;
	}



	public String getSasrv_lastupdate_time() {
		return sasrv_lastupdate_time;
	}



	public void setSasrv_lastupdate_time(String sasrv_lastupdate_time) {
		this.sasrv_lastupdate_time = sasrv_lastupdate_time;
	}



	public float getSasrv_duration() {
		return sasrv_duration;
	}



	public void setSasrv_duration(float sasrv_duration) {
		this.sasrv_duration = sasrv_duration;
	}



	public String getSasrv_id_list() {
		return sasrv_id_list;
	}



	public void setSasrv_id_list(String sasrv_id_list) {
		this.sasrv_id_list = sasrv_id_list;
	}



	public String getOverall_status() {
		return overall_status;
	}



	public void setOverall_status(String overall_status) {
		this.overall_status = overall_status;
	}



	public OnboardingRackDetailMgmt getMgmtDetail() {
		return mgmtDetail;
	}



	public void setMgmtDetail(OnboardingRackDetailMgmt mgmtDetail) {
		this.mgmtDetail = mgmtDetail;
	}



	public OnboardingRackDetailTraffic getTrafficDetail() {
		return trafficDetail;
	}



	public void setTrafficDetail(OnboardingRackDetailTraffic trafficDetail) {
		this.trafficDetail = trafficDetail;
	}

	


	public String getRack_arrive_time() {
		return rack_arrive_time;
	}



	public void setRack_arrive_time(String rack_arrive_time) {
		this.rack_arrive_time = rack_arrive_time;
	}



	



	public float getPreconfig_duration_after_receive() {
		return preconfig_duration_after_receive;
	}



	public void setPreconfig_duration_after_receive(
			float preconfig_duration_after_receive) {
		this.preconfig_duration_after_receive = preconfig_duration_after_receive;
	}



	public float getPrecabling_duration_after_receive() {
		return precabling_duration_after_receive;
	}



	public void setPrecabling_duration_after_receive(
			float precabling_duration_after_receive) {
		this.precabling_duration_after_receive = precabling_duration_after_receive;
	}



	public float getScanmoveinstall_duration_after_receive() {
		return scanmoveinstall_duration_after_receive;
	}



	public void setScanmoveinstall_duration_after_receive(
			float scanmoveinstall_duration_after_receive) {
		this.scanmoveinstall_duration_after_receive = scanmoveinstall_duration_after_receive;
	}



	public float getPlanvsinstall_duration_after_receive() {
		return planvsinstall_duration_after_receive;
	}



	public void setPlanvsinstall_duration_after_receive(
			float planvsinstall_duration_after_receive) {
		this.planvsinstall_duration_after_receive = planvsinstall_duration_after_receive;
	}



	public float getConfigtor_duration_after_receive() {
		return configtor_duration_after_receive;
	}



	public void setConfigtor_duration_after_receive(
			float configtor_duration_after_receive) {
		this.configtor_duration_after_receive = configtor_duration_after_receive;
	}



	public float getValidaterack_duration_after_receive() {
		return validaterack_duration_after_receive;
	}



	public void setValidaterack_duration_after_receive(
			float validaterack_duration_after_receive) {
		this.validaterack_duration_after_receive = validaterack_duration_after_receive;
	}



	public float getBootstrap_duration_after_receive() {
		return bootstrap_duration_after_receive;
	}



	public void setBootstrap_duration_after_receive(
			float bootstrap_duration_after_receive) {
		this.bootstrap_duration_after_receive = bootstrap_duration_after_receive;
	}



	public float getOnboarding_duration_after_receive() {
		return onboarding_duration_after_receive;
	}



	public void setOnboarding_duration_after_receive(
			float onboarding_duration_after_receive) {
		this.onboarding_duration_after_receive = onboarding_duration_after_receive;
	}



	public String toInsertRackDetailSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_onboarding_rack_details (rr_label,data_center,rack_id,rqsvr_id,site_receive_id,lgsrv_id,rqsvr_open_time,rqsvr_lastupdate_time,rqsvr_status,site_receive_open_time,site_receive_lastupdate_time,site_receive_status,lgsrv_open_time,lgsrv_lastupdate_time,lgsrv_status,site_receive_duration,lgsrv_duration,rqsvr_duration,validaterack_job_count,validaterack_job_success_rate,validaterack_job_first_start_time,validaterack_job_last_start_time,validaterack_job_duration,bootstrap_job_count,bootstrap_job_success_rate,bootstrap_job_first_start_time,bootstrap_job_last_start_time,bootstrap_job_duration,sasrv_start_time,sasrv_lastupdate_time,sasrv_duration,sasrv_id_list,sasrv_status_list,overall_status,alert_stage,configtor_error,last_message,rack_arrive_time,preconfig_duration_after_receive,precabling_duration_after_receive,scanmoveinstall_duration_after_receive,planvsinstall_duration_after_receive,configtor_duration_after_receive,validaterack_duration_after_receive,bootstrap_duration_after_receive,onboarding_duration_after_receive,site_planvsinstall_id,site_planvsinstall_open_time,site_planvsinstall_lastupdate_time,site_planvsinstall_status,site_planvsinstall_duration,oosla_status,oosla_ticket) values (").
		append("'").append(rr_label).append("',").
		append("'").append(data_center).append("',").
		append("'").append(rack_id).append("',").
		append("'").append(rqsvr_id).append("',").
		append("'").append(site_receive_id).append("',").
		append("'").append(lgsrv_id).append("',");
		if(rqsvr_open_time==null){
			stringBuilder.append(rqsvr_open_time).append(",");
		}else{
			stringBuilder.append("'").append(rqsvr_open_time).append("',");
		}
		if(rqsvr_lastupdate_time==null){
			stringBuilder.append(rqsvr_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(rqsvr_lastupdate_time).append("',");
		}
		
		stringBuilder.append("'").append(rqsvr_status).append("',");
		
		if(site_receive_open_time==null){
			stringBuilder.append(site_receive_open_time).append(",");
		}else{
			stringBuilder.append("'").append(site_receive_open_time).append("',");
		}
		if(site_receive_lastupdate_time==null){
			stringBuilder.append(site_receive_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(site_receive_lastupdate_time).append("',");
		}
		stringBuilder.append("'").append(site_receive_status).append("',");
		if(lgsrv_open_time==null){
			stringBuilder.append(lgsrv_open_time).append(",");
		}else{
			stringBuilder.append("'").append(lgsrv_open_time).append("',");
		}
		if(lgsrv_lastupdate_time==null){
			stringBuilder.append(lgsrv_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(lgsrv_lastupdate_time).append("',");
		}
		stringBuilder.append("'").append(lgsrv_status).append("',").
		append(site_receive_duration).append(",").
		append(lgsrv_duration).append(",").
		append(rqsvr_duration).append(",").
		append(validaterack_job_count).append(",").
		append(validaterack_job_success_rate).append(",");
		
		if(validaterack_job_first_start_time==null){
			stringBuilder.append(validaterack_job_first_start_time).append(",");
		}else{
			stringBuilder.append("'").append(validaterack_job_first_start_time).append("',");
		}
		if(validaterack_job_last_start_time==null){
			stringBuilder.append(validaterack_job_last_start_time).append(",");
		}else{
			stringBuilder.append("'").append(validaterack_job_last_start_time).append("',");
		}
		stringBuilder.append(validaterack_job_duration).append(",").
		append(bootstrap_job_count).append(",").
		append(bootstrap_job_success_rate).append(",");
		
		if(bootstrap_job_first_start_time==null){
			stringBuilder.append(bootstrap_job_first_start_time).append(",");
		}else{
			stringBuilder.append("'").append(bootstrap_job_first_start_time).append("',");
		}
		if(bootstrap_job_last_start_time==null){
			stringBuilder.append(bootstrap_job_last_start_time).append(",");
		}else{
			stringBuilder.append("'").append(bootstrap_job_last_start_time).append("',");
		}
		stringBuilder.append(bootstrap_job_duration).append(",");
		if(sasrv_start_time==null){
			stringBuilder.append(sasrv_start_time).append(",");
		}else{
			stringBuilder.append("'").append(sasrv_start_time).append("',");
		}
		if(sasrv_lastupdate_time==null){
			stringBuilder.append(sasrv_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(sasrv_lastupdate_time).append("',");
		}
		stringBuilder.append(sasrv_duration).append(",").
		append("'").append(sasrv_id_list).append("',").
		append("'").append(sasrv_status_list).append("',").
		append("'").append(overall_status).append("',").
		append("'").append(alert_stage).append("',").
		append("'").append(configtor_error).append("',").
		append("'").append(last_message).append("',").
		append("'").append(rack_arrive_time).append("',").	
		append(preconfig_duration_after_receive).append(",").
		append(precabling_duration_after_receive).append(",").
		append(scanmoveinstall_duration_after_receive).append(",").
		append(planvsinstall_duration_after_receive).append(",").
		append(configtor_duration_after_receive).append(",").
		append(validaterack_duration_after_receive).append(",").
		append(bootstrap_duration_after_receive).append(",").
		append(onboarding_duration_after_receive).append(",").
		append("'").append(site_planvsinstall_id).append("',");
		
		if(site_planvsinstall_open_time==null){
			stringBuilder.append(site_planvsinstall_open_time).append(",");
		}else{
			stringBuilder.append("'").append(site_planvsinstall_open_time).append("',");
		}
		if(site_planvsinstall_lastupdate_time==null){
			stringBuilder.append(site_planvsinstall_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(site_planvsinstall_lastupdate_time).append("',");
		}
		stringBuilder.append("'").append(site_planvsinstall_status).append("',").
		append(site_planvsinstall_duration).append(",").
		append("'").append(oosla_status).append("',").
		append("'").append(oosla_ticket).append("')");
		return stringBuilder.toString();
				
	}
	
	public String toUpdateRackTicketsDetailSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("update reparo_onboarding_rack_details set ").
		append("oosla_status='").append(oosla_status).append("',").
		append("oosla_ticket='").append(oosla_ticket).append("',").
		append("rr_label='").append(rr_label).append("',").
		append("data_center='").append(data_center).append("',").
		append("rack_id='").append(rack_id).append("',").
		append("rqsvr_id='").append(rqsvr_id).append("',").
		append("site_receive_id='").append(site_receive_id).append("',").
		append("lgsrv_id='").append(lgsrv_id).append("',");
		if(rqsvr_open_time==null){
			stringBuilder.append("rqsvr_open_time=").append(rqsvr_open_time).append(",");
		}else{
			stringBuilder.append("rqsvr_open_time='").append(rqsvr_open_time).append("',");
		}
		if(rqsvr_lastupdate_time==null){
			stringBuilder.append("rqsvr_lastupdate_time=").append(rqsvr_lastupdate_time).append(",");
		}else{
			stringBuilder.append("rqsvr_lastupdate_time='").append(rqsvr_lastupdate_time).append("',");
		}
		
		stringBuilder.append("rqsvr_status='").append(rqsvr_status).append("',");
		
		if(site_receive_open_time==null){
			stringBuilder.append("site_receive_open_time=").append(site_receive_open_time).append(",");
		}else{
			stringBuilder.append("site_receive_open_time='").append(site_receive_open_time).append("',");
		}
		if(site_receive_lastupdate_time==null){
			stringBuilder.append("site_receive_lastupdate_time=").append(site_receive_lastupdate_time).append(",");
		}else{
			stringBuilder.append("site_receive_lastupdate_time='").append(site_receive_lastupdate_time).append("',");
		}
		stringBuilder.append("site_receive_status='").append(site_receive_status).append("',");
		if(lgsrv_open_time==null){
			stringBuilder.append("lgsrv_open_time=").append(lgsrv_open_time).append(",");
		}else{
			stringBuilder.append("lgsrv_open_time='").append(lgsrv_open_time).append("',");
		}
		if(lgsrv_lastupdate_time==null){
			stringBuilder.append("lgsrv_lastupdate_time=").append(lgsrv_lastupdate_time).append(",");
		}else{
			stringBuilder.append("lgsrv_lastupdate_time='").append(lgsrv_lastupdate_time).append("',");
		}
		stringBuilder.append("lgsrv_status='").append(lgsrv_status).append("',").
		append("site_receive_duration=").append(site_receive_duration).append(",").
		append("lgsrv_duration=").append(lgsrv_duration).append(",").
		append("rqsvr_duration=").append(rqsvr_duration).append(",");			
		if(sasrv_start_time==null){
			stringBuilder.append("sasrv_start_time=").append(sasrv_start_time).append(",");
		}else{
			stringBuilder.append("sasrv_start_time='").append(sasrv_start_time).append("',");
		}
		if(sasrv_lastupdate_time==null){
			stringBuilder.append("sasrv_lastupdate_time=").append(sasrv_lastupdate_time).append(",");
		}else{
			stringBuilder.append("sasrv_lastupdate_time='").append(sasrv_lastupdate_time).append("',");
		}
		stringBuilder.append("sasrv_duration=").append(sasrv_duration).append(",").
		append("sasrv_id_list='").append(sasrv_id_list).append("',").
		append("sasrv_status_list='").append(sasrv_status_list).append("',").
		append("overall_status='").append(overall_status).append("',").
		append("alert_stage='").append(alert_stage).append("',").
		append("configtor_error='").append(configtor_error).append("',").
		append("last_message='").append(last_message).append("',").
		append("rack_arrive_time='").append(rack_arrive_time).append("',").
		append("preconfig_duration_after_receive=").append(preconfig_duration_after_receive).append(",").
		append("precabling_duration_after_receive=").append(precabling_duration_after_receive).append(",").
		append("scanmoveinstall_duration_after_receive=").append(scanmoveinstall_duration_after_receive).append(",").
		append("planvsinstall_duration_after_receive=").append(planvsinstall_duration_after_receive).append(",").
		append("configtor_duration_after_receive=").append(configtor_duration_after_receive).append(",").
		append("validaterack_duration_after_receive=").append(validaterack_duration_after_receive).append(",").
		append("bootstrap_duration_after_receive=").append(bootstrap_duration_after_receive).append(",").
		append("onboarding_duration_after_receive=").append(onboarding_duration_after_receive).append(",").
		append("site_planvsinstall_id='").append(site_planvsinstall_id).append("',");
		
		if(site_planvsinstall_open_time==null){
			stringBuilder.append("site_planvsinstall_open_time=").append(site_planvsinstall_open_time).append(",");
		}else{
			stringBuilder.append("site_planvsinstall_open_time='").append(site_planvsinstall_open_time).append("',");
		}
		if(site_planvsinstall_lastupdate_time==null){
			stringBuilder.append("site_planvsinstall_lastupdate_time=").append(site_planvsinstall_lastupdate_time).append(",");
		}else{
			stringBuilder.append("site_planvsinstall_lastupdate_time='").append(site_planvsinstall_lastupdate_time).append("',");
		}
		stringBuilder.append("site_planvsinstall_status='").append(site_planvsinstall_status).append("',").
		append("site_planvsinstall_duration=").append(site_planvsinstall_duration).append(" where rack_id='").append(rack_id).append("'");
		return stringBuilder.toString();
				
	}
	
	public String toUpdateRackJobsDetailSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("update reparo_onboarding_rack_details set ").
		append("validaterack_job_count=").append(validaterack_job_count).append(",").
		append("validaterack_job_success_rate=").append(validaterack_job_success_rate).append(",");
	
		if(validaterack_job_first_start_time==null){
			stringBuilder.append("validaterack_job_first_start_time=").append(validaterack_job_first_start_time).append(",");
		}else{
			stringBuilder.append("validaterack_job_first_start_time='").append(validaterack_job_first_start_time).append("',");
		}
		if(validaterack_job_last_start_time==null){
			stringBuilder.append("validaterack_job_last_start_time=").append(validaterack_job_last_start_time).append(",");
		}else{
			stringBuilder.append("validaterack_job_last_start_time='").append(validaterack_job_last_start_time).append("',");
		}
		stringBuilder.append("validaterack_job_duration=").append(validaterack_job_duration).append(",").
		append("bootstrap_job_count=").append(bootstrap_job_count).append(",").
		append("bootstrap_job_success_rate=").append(bootstrap_job_success_rate).append(",");
		
		if(bootstrap_job_first_start_time==null){
			stringBuilder.append("bootstrap_job_first_start_time=").append(bootstrap_job_first_start_time).append(",");
		}else{
			stringBuilder.append("bootstrap_job_first_start_time='").append(bootstrap_job_first_start_time).append("',");
		}
		if(bootstrap_job_last_start_time==null){
			stringBuilder.append("bootstrap_job_last_start_time=").append(bootstrap_job_last_start_time).append(",");
		}else{
			stringBuilder.append("bootstrap_job_last_start_time='").append(bootstrap_job_last_start_time).append("',");
		}
		stringBuilder.append("bootstrap_job_duration=").append(bootstrap_job_duration).append(" where rack_id='").append(rack_id).append("'");
		return stringBuilder.toString();
	}

}
