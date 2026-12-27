package com.ebay.cloud.reparo.jobs.hwvalidation;

import java.util.List;


public class HWValidationTest {
	String tc_id;
    int runs;
    int parallel_runs;
    int stop_if_fail;
    List<String> servers;
    int run_order;
    String additional_args;
    
    int active;	   
    int timeout;
    
    String repo;
    String reparo_command;
    
    
	public int getTimeout() {
		return timeout;
	}
	public void setTimeout(int timeout) {
		this.timeout = timeout;
	}
	public String getRepo() {
		return repo;
	}
	public void setRepo(String repo) {
		this.repo = repo;
	}
	
	public String getReparo_command() {
		return reparo_command;
	}
	public void setReparo_command(String reparo_command) {
		this.reparo_command = reparo_command;
	}
	public String getTc_id() {
		return tc_id;
	}
	public void setTc_id(String tc_id) {
		this.tc_id = tc_id;
	}
	public int getRuns() {
		return runs;
	}
	public void setRuns(int runs) {
		this.runs = runs;
	}
	public int getParallel_runs() {
		return parallel_runs;
	}
	public void setParallel_runs(int parallel_runs) {
		this.parallel_runs = parallel_runs;
	}
	
	
	public List<String> getServers() {
		return servers;
	}
	public void setServers(List<String> servers) {
		this.servers = servers;
	}
	public int getRun_order() {
		return run_order;
	}
	public void setRun_order(int run_order) {
		this.run_order = run_order;
	}
	public String getAdditional_args() {
		return additional_args;
	}
	public void setAdditional_args(String additional_args) {
		this.additional_args = additional_args;
	}
	
	public int getStop_if_fail() {
		return stop_if_fail;
	}
	public void setStop_if_fail(int stop_if_fail) {
		this.stop_if_fail = stop_if_fail;
	}
	public int getActive() {
		return active;
	}
	public void setActive(int active) {
		this.active = active;
	}
}
