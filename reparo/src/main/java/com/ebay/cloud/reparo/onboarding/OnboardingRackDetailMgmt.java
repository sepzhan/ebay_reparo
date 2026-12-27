package com.ebay.cloud.reparo.onboarding;

import com.ebay.cloud.reparo.util.DateUtil;

public class OnboardingRackDetailMgmt {
	private String rack_id;
	private String swpfa_mgmt_id;
	private String site_mgmt_scanmoveinstall_id;
	private String site_mgmt_precabling_id;
	private String network_mgmt_pre_id;
	private String network_mgmt_post_id;
	private String site_mgmt_scanmoveinstall_open_time;
	private String site_mgmt_scanmoveinstall_lastupdate_time;
	private String site_mgmt_scanmoveinstall_status;
	private String site_mgmt_precabling_open_time;
	private String site_mgmt_precabling_lastupdate_time;
	private String site_mgmt_precabling_status;
	private String swpfa_mgmt_open_time;
	private String swpfa_mgmt_lastupdate_time;
	private String swpfa_mgmt_status;
	private String network_mgmt_pre_open_time;
	private String network_mgmt_pre_lastupdate_time;
	private String network_mgmt_pre_status;
	private String network_mgmt_post_open_time;
	private String network_mgmt_post_lastupdate_time;
	private String network_mgmt_post_status;
	private float site_mgmt_scanmoveinstall_duration = -1;
	private float site_mgmt_precabling_duration = -1;
	private float swpfa_mgmt_duration = -1;
	private float network_mgmt_pre_duration = -1;
	private float network_mgmt_post_duration = -1;
	private int configtor_mgmt_job_count = 0;
	private float configtor_mgmt_job_success_rate = -1;
	private String configtor_mgmt_job_first_start_time;
	private String configtor_mgmt_job_last_start_time;
	private float configtor_mgmt_job_duration = -1;
	
	
	
	
	public String getRack_id() {
		return rack_id;
	}




	public void setRack_id(String rack_id) {
		this.rack_id = rack_id;
	}




	public String getSwpfa_mgmt_id() {
		return swpfa_mgmt_id;
	}




	public void setSwpfa_mgmt_id(String swpfa_mgmt_id) {
		this.swpfa_mgmt_id = swpfa_mgmt_id;
	}




	public String getSite_mgmt_scanmoveinstall_id() {
		return site_mgmt_scanmoveinstall_id;
	}




	public void setSite_mgmt_scanmoveinstall_id(String site_mgmt_scanmoveinstall_id) {
		this.site_mgmt_scanmoveinstall_id = site_mgmt_scanmoveinstall_id;
	}




	public String getSite_mgmt_precabling_id() {
		return site_mgmt_precabling_id;
	}




	public void setSite_mgmt_precabling_id(String site_mgmt_precabling_id) {
		this.site_mgmt_precabling_id = site_mgmt_precabling_id;
	}




	public String getNetwork_mgmt_pre_id() {
		return network_mgmt_pre_id;
	}




	public void setNetwork_mgmt_pre_id(String network_mgmt_pre_id) {
		this.network_mgmt_pre_id = network_mgmt_pre_id;
	}




	public String getNetwork_mgmt_post_id() {
		return network_mgmt_post_id;
	}




	public void setNetwork_mgmt_post_id(String network_mgmt_post_id) {
		this.network_mgmt_post_id = network_mgmt_post_id;
	}




	public String getSite_mgmt_scanmoveinstall_open_time() {
		return site_mgmt_scanmoveinstall_open_time;
	}




	public void setSite_mgmt_scanmoveinstall_open_time(
			String site_mgmt_scanmoveinstall_open_time) {
		this.site_mgmt_scanmoveinstall_open_time = site_mgmt_scanmoveinstall_open_time;
	}




	public String getSite_mgmt_scanmoveinstall_lastupdate_time() {
		return site_mgmt_scanmoveinstall_lastupdate_time;
	}




	public void setSite_mgmt_scanmoveinstall_lastupdate_time(
			String site_mgmt_scanmoveinstall_lastupdate_time) {
		this.site_mgmt_scanmoveinstall_lastupdate_time = site_mgmt_scanmoveinstall_lastupdate_time;
	}




	public String getSite_mgmt_scanmoveinstall_status() {
		return site_mgmt_scanmoveinstall_status;
	}




	public void setSite_mgmt_scanmoveinstall_status(
			String site_mgmt_scanmoveinstall_status) {
		this.site_mgmt_scanmoveinstall_status = site_mgmt_scanmoveinstall_status;
	}




	public String getSite_mgmt_precabling_open_time() {
		return site_mgmt_precabling_open_time;
	}




	public void setSite_mgmt_precabling_open_time(
			String site_mgmt_precabling_open_time) {
		this.site_mgmt_precabling_open_time = site_mgmt_precabling_open_time;
	}




	public String getSite_mgmt_precabling_lastupdate_time() {
		return site_mgmt_precabling_lastupdate_time;
	}




	public void setSite_mgmt_precabling_lastupdate_time(
			String site_mgmt_precabling_lastupdate_time) {
		this.site_mgmt_precabling_lastupdate_time = site_mgmt_precabling_lastupdate_time;
	}




	public String getSite_mgmt_precabling_status() {
		return site_mgmt_precabling_status;
	}




	public void setSite_mgmt_precabling_status(String site_mgmt_precabling_status) {
		this.site_mgmt_precabling_status = site_mgmt_precabling_status;
	}




	public String getSwpfa_mgmt_open_time() {
		return swpfa_mgmt_open_time;
	}




	public void setSwpfa_mgmt_open_time(String swpfa_mgmt_open_time) {
		this.swpfa_mgmt_open_time = swpfa_mgmt_open_time;
	}




	public String getSwpfa_mgmt_lastupdate_time() {
		return swpfa_mgmt_lastupdate_time;
	}




	public void setSwpfa_mgmt_lastupdate_time(String swpfa_mgmt_lastupdate_time) {
		this.swpfa_mgmt_lastupdate_time = swpfa_mgmt_lastupdate_time;
	}




	public String getSwpfa_mgmt_status() {
		return swpfa_mgmt_status;
	}




	public void setSwpfa_mgmt_status(String swpfa_mgmt_status) {
		this.swpfa_mgmt_status = swpfa_mgmt_status;
	}




	public String getNetwork_mgmt_pre_open_time() {
		return network_mgmt_pre_open_time;
	}




	public void setNetwork_mgmt_pre_open_time(String network_mgmt_pre_open_time) {
		this.network_mgmt_pre_open_time = network_mgmt_pre_open_time;
	}




	public String getNetwork_mgmt_pre_lastupdate_time() {
		return network_mgmt_pre_lastupdate_time;
	}




	public void setNetwork_mgmt_pre_lastupdate_time(
			String network_mgmt_pre_lastupdate_time) {
		this.network_mgmt_pre_lastupdate_time = network_mgmt_pre_lastupdate_time;
	}




	public String getNetwork_mgmt_pre_status() {
		return network_mgmt_pre_status;
	}




	public void setNetwork_mgmt_pre_status(String network_mgmt_pre_status) {
		this.network_mgmt_pre_status = network_mgmt_pre_status;
	}




	public String getNetwork_mgmt_post_open_time() {
		return network_mgmt_post_open_time;
	}




	public void setNetwork_mgmt_post_open_time(String network_mgmt_post_open_time) {
		this.network_mgmt_post_open_time = network_mgmt_post_open_time;
	}




	public String getNetwork_mgmt_post_lastupdate_time() {
		return network_mgmt_post_lastupdate_time;
	}




	public void setNetwork_mgmt_post_lastupdate_time(
			String network_mgmt_post_lastupdate_time) {
		this.network_mgmt_post_lastupdate_time = network_mgmt_post_lastupdate_time;
	}




	public String getNetwork_mgmt_post_status() {
		return network_mgmt_post_status;
	}




	public void setNetwork_mgmt_post_status(String network_mgmt_post_status) {
		this.network_mgmt_post_status = network_mgmt_post_status;
	}




	public float getSite_mgmt_scanmoveinstall_duration() {
		return site_mgmt_scanmoveinstall_duration;
	}




	public void setSite_mgmt_scanmoveinstall_duration(
			float site_mgmt_scanmoveinstall_duration) {
		this.site_mgmt_scanmoveinstall_duration = site_mgmt_scanmoveinstall_duration;
	}




	public float getSite_mgmt_precabling_duration() {
		return site_mgmt_precabling_duration;
	}




	public void setSite_mgmt_precabling_duration(float site_mgmt_precabling_duration) {
		this.site_mgmt_precabling_duration = site_mgmt_precabling_duration;
	}




	public float getSwpfa_mgmt_duration() {
		return swpfa_mgmt_duration;
	}




	public void setSwpfa_mgmt_duration(float swpfa_mgmt_duration) {
		this.swpfa_mgmt_duration = swpfa_mgmt_duration;
	}




	public float getNetwork_mgmt_pre_duration() {
		return network_mgmt_pre_duration;
	}




	public void setNetwork_mgmt_pre_duration(float network_mgmt_pre_duration) {
		this.network_mgmt_pre_duration = network_mgmt_pre_duration;
	}




	public float getNetwork_mgmt_post_duration() {
		return network_mgmt_post_duration;
	}




	public void setNetwork_mgmt_post_duration(float network_mgmt_post_duration) {
		this.network_mgmt_post_duration = network_mgmt_post_duration;
	}




	public int getConfigtor_mgmt_job_count() {
		return configtor_mgmt_job_count;
	}




	public void setConfigtor_mgmt_job_count(int configtor_mgmt_job_count) {
		this.configtor_mgmt_job_count = configtor_mgmt_job_count;
	}




	public float getConfigtor_mgmt_job_success_rate() {
		return configtor_mgmt_job_success_rate;
	}




	public void setConfigtor_mgmt_job_success_rate(
			float configtor_mgmt_job_success_rate) {
		this.configtor_mgmt_job_success_rate = configtor_mgmt_job_success_rate;
	}




	public String getConfigtor_mgmt_job_first_start_time() {
		return configtor_mgmt_job_first_start_time;
	}




	public void setConfigtor_mgmt_job_first_start_time(
			String configtor_mgmt_job_first_start_time) {
		this.configtor_mgmt_job_first_start_time = configtor_mgmt_job_first_start_time;
	}




	public String getConfigtor_mgmt_job_last_start_time() {
		return configtor_mgmt_job_last_start_time;
	}




	public void setConfigtor_mgmt_job_last_start_time(
			String configtor_mgmt_job_last_start_time) {
		this.configtor_mgmt_job_last_start_time = configtor_mgmt_job_last_start_time;
	}




	public float getConfigtor_mgmt_job_duration() {
		return configtor_mgmt_job_duration;
	}




	public void setConfigtor_mgmt_job_duration(float configtor_mgmt_job_duration) {
		this.configtor_mgmt_job_duration = configtor_mgmt_job_duration;
	}




	public String toInsertRackDetailMgmtSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_onboarding_rack_details_mgmt (rack_id,swpfa_mgmt_id,swpfa_mgmt_open_time,swpfa_mgmt_lastupdate_time,swpfa_mgmt_duration,swpfa_mgmt_status,site_mgmt_precabling_id,site_mgmt_precabling_open_time,site_mgmt_precabling_lastupdate_time,site_mgmt_precabling_status,site_mgmt_precabling_duration,network_mgmt_pre_id,network_mgmt_pre_open_time,network_mgmt_pre_lastupdate_time,network_mgmt_pre_duration,network_mgmt_pre_status,site_mgmt_scanmoveinstall_id,site_mgmt_scanmoveinstall_open_time,site_mgmt_scanmoveinstall_lastupdate_time,site_mgmt_scanmoveinstall_status,site_mgmt_scanmoveinstall_duration,network_mgmt_post_id,network_mgmt_post_open_time,network_mgmt_post_lastupdate_time,network_mgmt_post_duration,network_mgmt_post_status,configtor_mgmt_job_count,configtor_mgmt_job_success_rate,configtor_mgmt_job_first_start_time,configtor_mgmt_job_last_start_time,configtor_mgmt_job_duration) values (").
		append("'").append(rack_id).append("',").
		append("'").append(swpfa_mgmt_id).append("',");
		if(swpfa_mgmt_open_time==null){
			stringBuilder.append(swpfa_mgmt_open_time).append(",");
		}else{
			stringBuilder.append("'").append(swpfa_mgmt_open_time).append("',");
		}
		if(swpfa_mgmt_lastupdate_time==null){
			stringBuilder.append(swpfa_mgmt_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(swpfa_mgmt_lastupdate_time).append("',");
		}
		
		stringBuilder.append(swpfa_mgmt_duration).append(",").
		append("'").append(swpfa_mgmt_status).append("',").
		append("'").append(site_mgmt_precabling_id).append("',");
		
		if(site_mgmt_precabling_open_time==null){
			stringBuilder.append(site_mgmt_precabling_open_time).append(",");
		}else{
			stringBuilder.append("'").append(site_mgmt_precabling_open_time).append("',");
		}
		if(site_mgmt_precabling_lastupdate_time==null){
			stringBuilder.append(site_mgmt_precabling_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(site_mgmt_precabling_lastupdate_time).append("',");
		}
		
		
		stringBuilder.append("'").append(site_mgmt_precabling_status).append("',").
		append(site_mgmt_precabling_duration).append(",").
		append("'").append(network_mgmt_pre_id).append("',");
		
		
		if(network_mgmt_pre_open_time==null){
			stringBuilder.append(network_mgmt_pre_open_time).append(",");
		}else{
			stringBuilder.append("'").append(network_mgmt_pre_open_time).append("',");
		}
		if(network_mgmt_pre_lastupdate_time==null){
			stringBuilder.append(network_mgmt_pre_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(network_mgmt_pre_lastupdate_time).append("',");
		}
		
		
		
		stringBuilder.append(network_mgmt_pre_duration).append(",").
		append("'").append(network_mgmt_pre_status).append("',").
		append("'").append(site_mgmt_scanmoveinstall_id).append("',");
		
		
		
		if(site_mgmt_scanmoveinstall_open_time==null){
			stringBuilder.append(site_mgmt_scanmoveinstall_open_time).append(",");
		}else{
			stringBuilder.append("'").append(site_mgmt_scanmoveinstall_open_time).append("',");
		}
		if(site_mgmt_scanmoveinstall_lastupdate_time==null){
			stringBuilder.append(site_mgmt_scanmoveinstall_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(site_mgmt_scanmoveinstall_lastupdate_time).append("',");
		}
		
		stringBuilder.append("'").append(site_mgmt_scanmoveinstall_status).append("',").
		append(site_mgmt_scanmoveinstall_duration).append(",").
		append("'").append(network_mgmt_post_id).append("',");
		
		
		if(network_mgmt_post_open_time==null){
			stringBuilder.append(network_mgmt_post_open_time).append(",");
		}else{
			stringBuilder.append("'").append(network_mgmt_post_open_time).append("',");
		}
		if(network_mgmt_post_lastupdate_time==null){
			stringBuilder.append(network_mgmt_post_lastupdate_time).append(",");
		}else{
			stringBuilder.append("'").append(network_mgmt_post_lastupdate_time).append("',");
		}
		
		stringBuilder.append(network_mgmt_post_duration).append(",").
		append("'").append(network_mgmt_post_status).append("',").
		append(configtor_mgmt_job_count).append(",").
		append(configtor_mgmt_job_success_rate).append(",");
		
		if(configtor_mgmt_job_first_start_time==null){
			stringBuilder.append(configtor_mgmt_job_first_start_time).append(",");
		}else{
			stringBuilder.append("'").append(configtor_mgmt_job_first_start_time).append("',");
		}
		if(configtor_mgmt_job_last_start_time==null){
			stringBuilder.append(configtor_mgmt_job_last_start_time).append(",");
		}else{
			stringBuilder.append("'").append(configtor_mgmt_job_last_start_time).append("',");
		}
		
		stringBuilder.append(configtor_mgmt_job_duration).append(")");
		return stringBuilder.toString();
				
	}
	
	
	
	public String toUpdateRackTicketsDetailMgmtSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("update reparo_onboarding_rack_details_mgmt set ").		
		append("swpfa_mgmt_id='").append(swpfa_mgmt_id).append("',");
		if(swpfa_mgmt_open_time==null){
			stringBuilder.append("swpfa_mgmt_open_time=").append(swpfa_mgmt_open_time).append(",");
		}else{
			stringBuilder.append("swpfa_mgmt_open_time='").append(swpfa_mgmt_open_time).append("',");
		}
		if(swpfa_mgmt_lastupdate_time==null){
			stringBuilder.append("swpfa_mgmt_lastupdate_time=").append(swpfa_mgmt_lastupdate_time).append(",");
		}else{
			stringBuilder.append("swpfa_mgmt_lastupdate_time='").append(swpfa_mgmt_lastupdate_time).append("',");
		}
		
		stringBuilder.append("swpfa_mgmt_duration=").append(swpfa_mgmt_duration).append(",").
		append("swpfa_mgmt_status='").append(swpfa_mgmt_status).append("',").
		append("site_mgmt_precabling_id='").append(site_mgmt_precabling_id).append("',");
		
		if(site_mgmt_precabling_open_time==null){
			stringBuilder.append("site_mgmt_precabling_open_time=").append(site_mgmt_precabling_open_time).append(",");
		}else{
			stringBuilder.append("site_mgmt_precabling_open_time='").append(site_mgmt_precabling_open_time).append("',");
		}
		if(site_mgmt_precabling_lastupdate_time==null){
			stringBuilder.append("site_mgmt_precabling_lastupdate_time=").append(site_mgmt_precabling_lastupdate_time).append(",");
		}else{
			stringBuilder.append("site_mgmt_precabling_lastupdate_time='").append(site_mgmt_precabling_lastupdate_time).append("',");
		}
		
		
		stringBuilder.append("site_mgmt_precabling_status='").append(site_mgmt_precabling_status).append("',").
		append("site_mgmt_precabling_duration=").append(site_mgmt_precabling_duration).append(",").
		append("network_mgmt_pre_id='").append(network_mgmt_pre_id).append("',");
		
		
		if(network_mgmt_pre_open_time==null){
			stringBuilder.append("network_mgmt_pre_open_time=").append(network_mgmt_pre_open_time).append(",");
		}else{
			stringBuilder.append("network_mgmt_pre_open_time='").append(network_mgmt_pre_open_time).append("',");
		}
		if(network_mgmt_pre_lastupdate_time==null){
			stringBuilder.append("network_mgmt_pre_lastupdate_time=").append(network_mgmt_pre_lastupdate_time).append(",");
		}else{
			stringBuilder.append("network_mgmt_pre_lastupdate_time='").append(network_mgmt_pre_lastupdate_time).append("',");
		}
		
		
		
		stringBuilder.append("network_mgmt_pre_duration=").append(network_mgmt_pre_duration).append(",").
		append("network_mgmt_pre_status='").append(network_mgmt_pre_status).append("',").
		append("site_mgmt_scanmoveinstall_id='").append(site_mgmt_scanmoveinstall_id).append("',");
		
		
		
		if(site_mgmt_scanmoveinstall_open_time==null){
			stringBuilder.append("site_mgmt_scanmoveinstall_open_time=").append(site_mgmt_scanmoveinstall_open_time).append(",");
		}else{
			stringBuilder.append("site_mgmt_scanmoveinstall_open_time='").append(site_mgmt_scanmoveinstall_open_time).append("',");
		}
		if(site_mgmt_scanmoveinstall_lastupdate_time==null){
			stringBuilder.append("site_mgmt_scanmoveinstall_lastupdate_time=").append(site_mgmt_scanmoveinstall_lastupdate_time).append(",");
		}else{
			stringBuilder.append("site_mgmt_scanmoveinstall_lastupdate_time='").append(site_mgmt_scanmoveinstall_lastupdate_time).append("',");
		}
		
		stringBuilder.append("site_mgmt_scanmoveinstall_status='").append(site_mgmt_scanmoveinstall_status).append("',").
		append("site_mgmt_scanmoveinstall_duration=").append(site_mgmt_scanmoveinstall_duration).append(",").
		append("network_mgmt_post_id='").append(network_mgmt_post_id).append("',");
		
		
		if(network_mgmt_post_open_time==null){
			stringBuilder.append("network_mgmt_post_open_time=").append(network_mgmt_post_open_time).append(",");
		}else{
			stringBuilder.append("network_mgmt_post_open_time='").append(network_mgmt_post_open_time).append("',");
		}
		if(network_mgmt_post_lastupdate_time==null){
			stringBuilder.append("network_mgmt_post_lastupdate_time=").append(network_mgmt_post_lastupdate_time).append(",");
		}else{
			stringBuilder.append("network_mgmt_post_lastupdate_time='").append(network_mgmt_post_lastupdate_time).append("',");
		}
		
		stringBuilder.append("network_mgmt_post_duration=").append(network_mgmt_post_duration).append(",").
		append("network_mgmt_post_status='").append(network_mgmt_post_status).append("'").append(" where rack_id='").append(rack_id).append("'");
		return stringBuilder.toString();
				
	}
	
	
	
	public String toUpdateRackJobsDetailMgmtSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("update reparo_onboarding_rack_details_mgmt set ").				
		append("configtor_mgmt_job_count=").append(configtor_mgmt_job_count).append(",").
		append("configtor_mgmt_job_success_rate=").append(configtor_mgmt_job_success_rate).append(",");
		
		if(configtor_mgmt_job_first_start_time==null){
			stringBuilder.append("configtor_mgmt_job_first_start_time=").append(configtor_mgmt_job_first_start_time).append(",");
		}else{
			stringBuilder.append("configtor_mgmt_job_first_start_time='").append(configtor_mgmt_job_first_start_time).append("',");
		}
		if(configtor_mgmt_job_last_start_time==null){
			stringBuilder.append("configtor_mgmt_job_last_start_time=").append(configtor_mgmt_job_last_start_time).append(",");
		}else{
			stringBuilder.append("configtor_mgmt_job_last_start_time='").append(configtor_mgmt_job_last_start_time).append("',");
		}
		
		stringBuilder.append("configtor_mgmt_job_duration=").append(configtor_mgmt_job_duration).append(" where rack_id='").append(rack_id).append("'");
		return stringBuilder.toString();
				
	}
	
	
}
