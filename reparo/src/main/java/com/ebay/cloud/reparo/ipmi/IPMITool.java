package com.ebay.cloud.reparo.ipmi;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC.Counters;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;

public class IPMITool {

	public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("bmc.connect.timeout", 25);
	
	
	public static String execIgnoreDir(final String command, final int timeout) {
		Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
       
        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                	Process process = null;
					InputStream is = null;
                	try {
                		String[] cmd = { "bash","-c" ,"timeout "+(timeout+10)+" "+command };
                    	ProcessBuilder pb = new ProcessBuilder(cmd);
						pb.redirectErrorStream(true);
                		process = pb.start();
						is = process.getInputStream();
                        InputStreamReader isr = new InputStreamReader(is);
                        BufferedReader br = new BufferedReader(isr);
                        String temp;
                        StringBuilder response = new StringBuilder();
                        while ((temp = br.readLine()) != null) {
                            response.append(temp+"\n");
                        }
                        LOG.DEBUG(IPMITool.class, "Local execution output: " + response.toString());
                        if (PaasContext.isStaging()){
                        	LOG.INFO(IPMITool.class, "Local execution output: " + response.toString());
            			}
                        try {
                            int exitValue = process.waitFor();
                            LOG.INFO(IPMITool.class, "Exit Value for command "+command+" is " + exitValue);
                        } catch (InterruptedException e) {
                            //ignore
                        }
                        return response.toString();
					} finally {
						if (null != process) {
							try {
								process.destroy();
							} catch (Exception ignore) {
								// ignore
							}
						}
						if (null != is) {
							try {
								is.close();
							} catch (Exception ignore) {
								// ignore
							}
						}
					}
                    
                }
            });
            String resp = future.get(timeout, TimeUnit.SECONDS);
            if (resp == null || StringUtils.isBlank(resp)) {
				LOG.DEBUG(IPMITool.class, "Error: No response from " + command);
				return "Error: No response from command";
            }

            LOG.DEBUG(IPMITool.class, "Local response [" + command + "]: " + resp.toString());
            return resp;
        } catch (Exception ex) {
            String error = " Error: " + ex.toString();
            if (error.indexOf("TimeoutException") > 0) {
                error = " Error: timed out after " + timeout + " sec (ILOM lan issue!)";
            } else if (ex.getCause() != null) {
                error = "Error: "+ex.getCause().getMessage();
            }
            LOG.INFO(IPMITool.class, "Local command failure: " + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            return error;
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        } 
	}



	public static String execIgnoreDir2(final String command, final int timeout) {
		Future<String> future = null;
		final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);

		try {
			future = executor.submit(new Callable<String>() {
				public String call() throws Exception {
					Process process = null;
					BufferedReader br = null;
					try {
						String[] cmd = { "bash","-c" ,"timeout --kill-after "+(timeout+1)+" "+timeout+" "+command };
						ProcessBuilder pb = new ProcessBuilder(cmd);
						pb.redirectErrorStream(true);
						process = pb.start();
						InputStream is = process.getInputStream();
						InputStreamReader isr = new InputStreamReader(is);
						br = new BufferedReader(isr);
						String temp;
						StringBuilder response = new StringBuilder();
						while ((temp = br.readLine()) != null) {
							response.append(temp+"\n");
						}
						LOG.DEBUG(IPMITool.class, "Local execution output: " + response.toString());
						if (PaasContext.isStaging()){
							LOG.INFO(IPMITool.class, "Local execution output: " + response.toString());
						}
						try {
							process.waitFor(timeout, TimeUnit.SECONDS);
							//LOG.INFO(IPMITool.class, "Exit Value for command "+command+" is " + exitValue);
						} catch (InterruptedException e) {
							//ignore
						}
						return response.toString();
					} finally {
						if (null != process) {
							try {
								process.destroyForcibly();
							} catch (Exception ignore) {
								// ignore
							}
						}
						if (null != br) {
							try {
								br.close();
							} catch (Exception ignore) {
								// ignore
							}
						}
					}

				}
			});
			String resp = future.get(timeout, TimeUnit.SECONDS);
			if (resp == null || StringUtils.isBlank(resp)) {
				LOG.DEBUG(IPMITool.class, "Error: No response from " + command);
				return "Error: No response from command";
			}

			LOG.DEBUG(IPMITool.class, "Local response [" + command + "]: " + resp.toString());
			return resp;
		} catch (Exception ex) {
			String error = " Error: " + ex.toString();
			if (error.indexOf("TimeoutException") > 0) {
				error = " Error: timed out after " + timeout + " sec (ILOM lan issue!)";
			} else if (ex.getCause() != null) {
				error = "Error: "+ex.getCause().getMessage();
			}
			LOG.INFO(IPMITool.class, "Local command failure: " +
					" Error: " +
					(ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
			return error;
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
	}


	public static String exec(final String command, final int timeout) {
		
		Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
       
        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                	Process process = null;
                	try {
                		String[] cmd = { "bash","-c" ,"timeout "+(timeout+10)+(StringUtils.containsIgnoreCase(command, "redfishtool")?" ":" ../")+command };
                		if(PaasContext.isDev()) {
                			cmd[2] = "timeout "+(timeout+10)+" "+command;
                		}
                    	ProcessBuilder pb = new ProcessBuilder(cmd);
                    	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
                    	LOG.INFO(this, "local script location :"+PaasContext.getHome()+scriptsHome);
                    	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
                    	if (!ipmiScripts.exists()) {
                    		LOG.INFO(IPMITool.class, "Scripts could not be found at " + PaasContext.getHome()+scriptsHome);
                    		LOG.INFO(IPMITool.class, "Looking for scripts at - " + PaasContext.getHome()+"/.."+scriptsHome);
                    		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
                    	}
                		pb.directory(ipmiScripts);
                		process = pb.start();
                		try {
                			Counters.IPMIRequests.increment();
                		}catch(Exception ignore) {}
                        InputStream is = process.getInputStream();
                        InputStreamReader isr = new InputStreamReader(is);
                        BufferedReader br = new BufferedReader(isr);
                        String temp;
                        StringBuilder response = new StringBuilder();
                        while ((temp = br.readLine()) != null) {
                            response.append(temp+"\n");
                        }
                        
                        is = process.getErrorStream();
                        isr = new InputStreamReader(is);
                        br = new BufferedReader(isr);
                        
                        while ((temp = br.readLine()) != null) {
                            response.append(temp+"\n");
                        }
                        LOG.INFO(IPMITool.class, "Local ipmitool execution output: " + response.toString());
                        try {
                            int exitValue = process.waitFor();
                            LOG.DEBUG(IPMITool.class, "Exit Value for command "+command+" is " + exitValue);
                        } catch (InterruptedException e) {
                            //ignore
                        }
                        return response.toString();
					} finally {
						if (null != process) {
							try {
								process.destroy();
							} catch (Exception ignore) {
								// ignore
							}
						}
					}
                    
                }
            });
            String resp = null;
            try {
            	resp = future.get(timeout, TimeUnit.SECONDS);
            }catch(Exception ignore) {}
            if (resp == null || StringUtils.isBlank(resp)) {
				LOG.DEBUG(IPMITool.class, "Error: No response from Local "+(StringUtils.containsIgnoreCase(command, "redfishtool")?"Redfish":"IPMI")+" Tool " + command);
				return "Error: No response from Local "+(StringUtils.containsIgnoreCase(command, "redfishtool")?"Redfish":"IPMI")+" Tool";
            }

            LOG.DEBUG(IPMITool.class, "Local "+(StringUtils.containsIgnoreCase(command, "redfishtool")?"Redfish":"IPMI")+" Tool response [" + command + "]: " + resp.toString());
            return resp;
        } catch (Exception ex) {
            String error = " Error: " + ex.toString();
            if (error.indexOf("TimeoutException") > 0) {
                error = " Error: Local "+(StringUtils.containsIgnoreCase(command, "redfishtool")?"Redfish":"IPMI")+" timed out after " + timeout + " sec (ILOM lan issue!)";
            } else if (ex.getCause() != null) {
                error = "Error: "+ex.getCause().getMessage();
            }
            LOG.INFO(IPMITool.class, "Local "+(StringUtils.containsIgnoreCase(command, "redfishtool")?"Redfish":"IPMI")+" tool failure: " + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            return error;
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        } 
	}

	/**
	 * used for instead of original method can execute sol activate/deacticate on spc machine.
	 * @param bmc
	 * @param command
	 * @param timeout
	 * @return
	 */
	public static String solExec(final BMC bmc, final String command, int timeout) {
		try {
			return solExec(command, timeout);
		} catch (Exception e) {
			LOG.ERROR(IPMITool.class, e, "SOL command local execution failed");
			return "Error: "+e.getMessage();
		} 
	}
	
	
	public static String solExecSync(final String command, final int timeout, final String logFile, final String keyword) {
		Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
        String resp = null;
        final String sessionName = (logFile==null?"sessionName":logFile.replaceAll("\\.", ""));
    	final String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                	Process process = null;
                	try {
                		String[] cmd = { "bash","-c" ,"tmux new -s test_"+sessionName+" -d; tmux send-keys -t test_"+sessionName+" \""+command+"\" Enter" };    
        	            //LOG.INFO(IPMITool.class, "Local sol activate execution command: " + "screen -S test_"+logFile+" -d -m bash -c \""+command+"\"");

                    	ProcessBuilder pb = new ProcessBuilder(cmd);
                    	pb.redirectErrorStream(true);
                    	
                    	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
                    	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
                    	if (!ipmiScripts.exists()) {
                    		LOG.DEBUG(this, "Scripts could not be found at " + PaasContext.getHome()+scriptsHome);
                    		LOG.DEBUG(this, "Looking for scripts at - " + PaasContext.getHome()+"/../"+scriptsHome);
                    		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
                    	}
                		pb.directory(ipmiScripts);
                		Date start = new Date();
                		process = pb.start();
                		try {
                			Counters.IPMIRequests.increment();
                		}catch(Exception ignore) {}
                		LOG.INFO(IPMITool.class, "start to execute: " + "tmux new -s test_"+sessionName+" -d; tmux send-keys -t test_"+sessionName+" \""+command+"\" Enter");
                		int c = 2;
                		while(c>0){
                			Process process3 = null;
    	            		try {
    	            			String[] cmd3 = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" Enter" };                
    		                	ProcessBuilder pb3 = new ProcessBuilder(cmd3);
    		                	pb3.directory(ipmiScripts);            		
    		            		process3 = pb3.start();
    		            		c--;
    		            		Thread.sleep(1000);
    						} finally {
    							if (null != process3) {
    								try {
    									process3.destroy();
    								} catch (Exception ignore) {
    									// ignore
    								}
    							}
    						}
    	            		
                		}

                		File log =  new File(appWorkPath+"/logs/"+logFile);
                		Thread.sleep(3000);
                		String resp = null;
                		while(log.exists()){
                			LOG.INFO(IPMITool.class, "log file exists " + logFile);
                    		try{
                    			resp = FileUtils.readFileToString(log, "utf-8");
                    			if(StringUtils.isNotBlank(keyword)&& keyword.startsWith("rex:")){
                    				String rex = keyword.substring(4);
                    				Pattern pattern = Pattern.compile(rex, Pattern.DOTALL);
                    	            Matcher matcher = pattern.matcher(resp);
                    	            if(matcher.matches()){
    	                	            LOG.INFO(IPMITool.class, "Local sol activate execution log: " + logFile);
    	                	            Process process2 = null;
    	    	                		try{      
    	                            		
    	                	            	String[] cmd2 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt | col -bp |tee "+appWorkPath+"/logs/"+logFile+".txt" };
    	                	            	LOG.INFO(IPMITool.class, "start to execute: " + cmd2[2]);
    	                	            	
    	                	            	ProcessBuilder pb2 = new ProcessBuilder(cmd2);
    	                	            	pb2.redirectErrorStream(true);                	            	
    	                	        		pb2.directory(ipmiScripts);        		
    	                	        		process2 = pb2.start();
    	                	            	
    	                	            	InputStream is = process2.getInputStream();
    	                                    InputStreamReader isr = new InputStreamReader(is);
    	                                    BufferedReader br = new BufferedReader(isr);
    	                                    String temp;
    	                                    StringBuilder response = new StringBuilder();
    	                                    while ((temp = br.readLine()) != null) {
    	                                        response.append(temp+"\n");
    	                                    }
    	                                    int exitValue = -1;
    	                                    try {
    	                                        exitValue = process2.waitFor();
    	                                        LOG.INFO(IPMITool.class, "Exit Value for command "+cmd2[2]+" is " + exitValue);
    	                                    } catch (InterruptedException e) {
    	                                        //ignore
    	                                    }
    	                                    
    	                                    //File log2 =  new File(PaasContext.getHome()+"/"+scriptsHome+"/"+logFile+".txt");
    	                                	if(exitValue==0){
    	                                		if(StringUtils.containsIgnoreCase(response.toString(), "col: Invalid or incomplete multibyte or wide character")) {
    	                                			Process process22 = null;
    	                                			try {
	    	                                			String[] cmd22 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt |tee "+appWorkPath+"/logs/"+logFile+".txt" };
	    	    	                	            	LOG.INFO(IPMITool.class, "start to execute: " + cmd22[2]);
	    	    	                	            	
	    	    	                	            	ProcessBuilder pb22 = new ProcessBuilder(cmd22);
	    	    	                	            	pb22.redirectErrorStream(true);                	            	
	    	    	                	        		pb22.directory(ipmiScripts);        		
	    	    	                	        		process22 = pb22.start();
	    	    	                	            	
	    	    	                	            	InputStream is2 = process22.getInputStream();
	    	    	                                    InputStreamReader isr2 = new InputStreamReader(is2);
	    	    	                                    BufferedReader br2 = new BufferedReader(isr2);
	    	    	                                    String temp2;
	    	    	                                    StringBuilder response2 = new StringBuilder();
	    	    	                                    while ((temp2 = br2.readLine()) != null) {
	    	    	                                        response2.append(temp2+"\n");
	    	    	                                    }
	    	    	                                    int exitValue2 = -1;
	    	    	                                    try {
	    	    	                                        exitValue2 = process22.waitFor();
	    	    	                                        LOG.INFO(IPMITool.class, "Exit Value for command "+cmd22[2]+" is " + exitValue);
	    	    	                                    } catch (InterruptedException e) {
	    	    	                                        //ignore
	    	    	                                    }
	    	    	                                    if(exitValue2==0) {
	    	    	                                    	resp = response2.toString();
	    	    	                                    }
    	                                			}catch(Exception ignore){} finally {
    	        										if (null != process22) {
    	        											try {
    	        												process22.destroy();
    	        											} catch (Exception ignore) {
    	        												// ignore
    	        											}
    	        										}
    	        									}
    	                                		}else {
    	                                			resp = response.toString();
    	                                		}
    	                                	}
    	                	            		            	
    	                            	}catch(Exception ignore){} finally {
    										if (null != process2) {
    											try {
    												process2.destroy();
    											} catch (Exception ignore) {
    												// ignore
    											}
    										}
    									}
    	    	                		return resp;
                    	            }
                    			}else if(StringUtils.isNotBlank(keyword) && resp.contains(keyword)){
                    				LOG.INFO(IPMITool.class, "Local sol activate execution log: " + logFile);
                    				Process process2 = null;
        	                		try{      
                                		
                    	            	String[] cmd2 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt | col -bp |tee "+appWorkPath+"/logs/"+logFile+".txt" };
                    	            	LOG.INFO(IPMITool.class, "start to execute: " + cmd2[2]);
                    	            	
                    	            	ProcessBuilder pb2 = new ProcessBuilder(cmd2);
                    	            	pb2.redirectErrorStream(true);                	            	
                    	        		pb2.directory(ipmiScripts);        		
                    	        		process2 = pb2.start();
                    	            	
                    	            	InputStream is = process2.getInputStream();
                                        InputStreamReader isr = new InputStreamReader(is);
                                        BufferedReader br = new BufferedReader(isr);
                                        String temp;
                                        StringBuilder response = new StringBuilder();
                                        while ((temp = br.readLine()) != null) {
                                            response.append(temp+"\n");
                                        }
                                        int exitValue = -1;
                                        try {
                                            exitValue = process2.waitFor();
                                            LOG.INFO(IPMITool.class, "Exit Value for command "+cmd2[2]+" is " + exitValue);
                                        } catch (InterruptedException e) {
                                            //ignore
                                        }
                                        
                                        //File log2 =  new File(PaasContext.getHome()+"/"+scriptsHome+"/"+logFile+".txt");
                                    	if(exitValue==0){
                                    		if(StringUtils.containsIgnoreCase(response.toString(), "col: Invalid or incomplete multibyte or wide character")) {
	                                			Process process22 = null;
	                                			try {
    	                                			String[] cmd22 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt |tee "+appWorkPath+"/logs/"+logFile+".txt" };
    	    	                	            	LOG.INFO(IPMITool.class, "start to execute: " + cmd22[2]);
    	    	                	            	
    	    	                	            	ProcessBuilder pb22 = new ProcessBuilder(cmd22);
    	    	                	            	pb22.redirectErrorStream(true);                	            	
    	    	                	        		pb22.directory(ipmiScripts);        		
    	    	                	        		process22 = pb22.start();
    	    	                	            	
    	    	                	            	InputStream is2 = process22.getInputStream();
    	    	                                    InputStreamReader isr2 = new InputStreamReader(is2);
    	    	                                    BufferedReader br2 = new BufferedReader(isr2);
    	    	                                    String temp2;
    	    	                                    StringBuilder response2 = new StringBuilder();
    	    	                                    while ((temp2 = br2.readLine()) != null) {
    	    	                                        response2.append(temp2+"\n");
    	    	                                    }
    	    	                                    int exitValue2 = -1;
    	    	                                    try {
    	    	                                        exitValue2 = process22.waitFor();
    	    	                                        LOG.INFO(IPMITool.class, "Exit Value for command "+cmd22[2]+" is " + exitValue);
    	    	                                    } catch (InterruptedException e) {
    	    	                                        //ignore
    	    	                                    }
    	    	                                    if(exitValue2==0) {
    	    	                                    	resp = response2.toString();
    	    	                                    }
	                                			}catch(Exception ignore){} finally {
	        										if (null != process22) {
	        											try {
	        												process22.destroy();
	        											} catch (Exception ignore) {
	        												// ignore
	        											}
	        										}
	        									}
	                                		}else {
	                                			resp = response.toString();
	                                		}
                                    	}
                    	            		            	
                                	}catch(Exception ignore){} finally {
    									if (null != process2) {
    										try {
    											process2.destroy();
    										} catch (Exception ignore) {
    											// ignore
    										}
    									}
    								}

                    				return resp;
                    			}
                    			Date now = new Date();
                    			if((now.getTime()-start.getTime())>(timeout*1000)){
                    				LOG.INFO(IPMITool.class, "Local sol activate execution log: " + logFile);
                                	LOG.DEBUG(IPMITool.class, "sol activate time out. response is: "+resp);
                                	Process process2 = null;
                                	try{      
                                		
                    	            	String[] cmd2 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt | col -bp |tee "+appWorkPath+"/logs/"+logFile+".txt" };
                    	            	LOG.INFO(IPMITool.class, "start to execute: " + cmd2[2]);
                    	            	
                    	            	ProcessBuilder pb2 = new ProcessBuilder(cmd2);
                    	            	pb2.redirectErrorStream(true);                	            	
                    	        		pb2.directory(ipmiScripts);        		
                    	        		process2 = pb2.start();
                    	            	
                    	            	InputStream is = process2.getInputStream();
                                        InputStreamReader isr = new InputStreamReader(is);
                                        BufferedReader br = new BufferedReader(isr);
                                        String temp;
                                        StringBuilder response = new StringBuilder();
                                        while ((temp = br.readLine()) != null) {
                                            response.append(temp+"\n");
                                        }
                                        int exitValue = -1;
                                        try {
                                            exitValue = process2.waitFor();
                                            LOG.INFO(IPMITool.class, "Exit Value for command "+cmd2[2]+" is " + exitValue);
                                        } catch (InterruptedException e) {
                                            //ignore
                                        }
                                        
                                        //File log2 =  new File(PaasContext.getHome()+"/"+scriptsHome+"/"+logFile+".txt");
                                    	if(exitValue==0){
                                    		if(StringUtils.containsIgnoreCase(response.toString(), "col: Invalid or incomplete multibyte or wide character")) {
	                                			Process process22 = null;
	                                			try {
    	                                			String[] cmd22 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt |tee "+appWorkPath+"/logs/"+logFile+".txt" };
    	    	                	            	LOG.INFO(IPMITool.class, "start to execute: " + cmd22[2]);
    	    	                	            	
    	    	                	            	ProcessBuilder pb22 = new ProcessBuilder(cmd22);
    	    	                	            	pb22.redirectErrorStream(true);                	            	
    	    	                	        		pb22.directory(ipmiScripts);        		
    	    	                	        		process22 = pb22.start();
    	    	                	            	
    	    	                	            	InputStream is2 = process22.getInputStream();
    	    	                                    InputStreamReader isr2 = new InputStreamReader(is2);
    	    	                                    BufferedReader br2 = new BufferedReader(isr2);
    	    	                                    String temp2;
    	    	                                    StringBuilder response2 = new StringBuilder();
    	    	                                    while ((temp2 = br2.readLine()) != null) {
    	    	                                        response2.append(temp2+"\n");
    	    	                                    }
    	    	                                    int exitValue2 = -1;
    	    	                                    try {
    	    	                                        exitValue2 = process22.waitFor();
    	    	                                        LOG.INFO(IPMITool.class, "Exit Value for command "+cmd22[2]+" is " + exitValue);
    	    	                                    } catch (InterruptedException e) {
    	    	                                        //ignore
    	    	                                    }
    	    	                                    if(exitValue2==0) {
    	    	                                    	resp = response2.toString();
    	    	                                    }
	                                			}catch(Exception ignore){} finally {
	        										if (null != process22) {
	        											try {
	        												process22.destroy();
	        											} catch (Exception ignore) {
	        												// ignore
	        											}
	        										}
	        									}
	                                		}else {
	                                			resp = response.toString();
	                                		}
                                    	}
                    	            		            	
                                	}catch(Exception ignore){} finally {
    									if (null != process2) {
    										try {
    											process2.destroy();
    										} catch (Exception ignore) {
    											// ignore
    										}
    									}
    								}
                                	                            	
                                	return resp;
                                }
                    			Thread.sleep(5000);
                    		}catch(Exception ignore){
                    			
                    		}
                		}
                        return resp;
					} finally {
						if (null != process) {
							try {
								process.destroy();
							} catch (Exception ignore) {
								// ignore
							}
						}
					}
                }
            });
            resp = future.get(timeout+20, TimeUnit.SECONDS);
            
            
        } catch (Exception ex) {            
            LOG.INFO(IPMITool.class, "Local sol acticate failure: " + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            if(StringUtils.isNotBlank(logFile)){
            	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");            	
            	File log =  new File(PaasContext.getHome()+appWorkPath+"/logs/"+logFile+".txt");
            	if(!log.exists()){
            		log = new File(PaasContext.getHome()+appWorkPath+"/logs/"+logFile);
            	}            	
            	
        		try{
        			resp = FileUtils.readFileToString(log, "utf-8");
        		}catch(Exception ignore){}
        		LOG.INFO(IPMITool.class, "Local sol activate execution log: " + logFile);
            }
            
        } finally {        	        
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
            String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
            File log =  new File(appWorkPath+"/logs/"+logFile);
            if(log.exists()){
            	log.delete();
            }
            log =  new File(appWorkPath+"/logs/"+logFile+".txt");
            if(log.exists()){
            	log.delete();
            }
            
            String[] cmd = { "bash","-c" ,"tmux kill-session -t test_"+sessionName };                
        	ProcessBuilder pb = new ProcessBuilder(cmd);
        	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
        	if (!ipmiScripts.exists()) {
        		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
        	}
        	pb.directory(ipmiScripts);    
        	pb.redirectErrorStream(true);
        	Process process = null;
        	BufferedReader bufferedReader = null;
    		try {
    			process =  pb.start();
    			bufferedReader = new BufferedReader(new InputStreamReader(process.getInputStream())) ;
    			String line = null;
    			while( (line = bufferedReader.readLine()) != null ) {
    				//loop to consume output of  the process in case dead lock
    			}
    			process.waitFor();
			} catch (IOException ignore) {} catch (InterruptedException e) {
				
			}
    		finally {
    			if (null != process) {
    				process.destroy();
    			}
    			if (bufferedReader != null) {
    				try {
    					bufferedReader.close();
    				} catch (IOException ioe) {
    					// nothing to see here
    				}
    			}
			}
            
        } 
        return resp;
	}
	
	
	
	
	
	////////////
	
	public static boolean solExecASyncLogin(final String solCommand, final String logFile, final String exeCommand) {
		Process process = null;
		try{
	        final String sessionName = (logFile==null?"sessionName":logFile.replaceAll("\\.", ""));
	    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

            //String[] cmd = { "bash","-c" ,"screen -S test_"+logFile+" -d -m bash -c \""+solCommand+"\"" };
			String[] cmd = { "bash","-c" ,"tmux new -s test_"+sessionName+" -d; tmux send-keys -t test_"+sessionName+" \""+solCommand+"\" Enter" };
        	ProcessBuilder pb = new ProcessBuilder(cmd);
        	pb.redirectErrorStream(true);
        	
        	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
        	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
        	if (!ipmiScripts.exists()) {
        		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
        	}
    		pb.directory(ipmiScripts);
    		process = pb.start();  
    		try {
    			Counters.IPMIRequests.increment();
    		}catch(Exception ignore) {}
    		int c = 50;
    		while(c>0){
        		Thread.sleep(5000);        		
        		File log =  new File(appWorkPath+"/logs/"+logFile);
        		if(log.exists()){        		
	        		String logString = FileUtils.readFileToString(log, "utf-8");
	        		if(StringUtils.isNotBlank(logString) && logString.trim().endsWith("login:")){
	        			Process process3 = null;
	        			Process process4  = null;
	        			try {
	        				LOG.INFO(IPMITool.class, "login start:>>> verified");
		        			//String[] cmd3 = { "bash","-c" ," screen -S test_"+logFile+" -p 0 -X stuff 'root^M'" };
	        				String[] cmd3 = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" 'root' Enter" };
		                    ProcessBuilder pb3 = new ProcessBuilder(cmd3);
		                    pb3.directory(ipmiScripts);
		                    process3 = pb3.start();
		                    LOG.INFO(IPMITool.class, "login log name entered:>>>");
		                    Thread.sleep(1000);        		
		                    //String[] cmd4 = { "bash","-c" ," screen -S test_"+logFile+" -p 0 -X stuff '"+PaasContext.getMiniOSPassword().replaceAll("\\^", "\\\\^")+"^M'" };
		                    String[] cmd4 = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" '"+PaasContext.getMiniOSPassword()+"' Enter" };
		                    ProcessBuilder pb4 = new ProcessBuilder(cmd4);
		                    pb4.directory(ipmiScripts);
		                    process4 = pb4.start();
		                    LOG.INFO(IPMITool.class, "login log pswd entered:>>>"+"tmux send-keys -t test_"+sessionName+" '"+PaasContext.getMiniOSPassword()+"' Enter");
		                    
		                    Thread.sleep(5000);
		                    
	                		logString = FileUtils.readFileToString(log, "utf-8");
	                		//LOG.INFO(IPMITool.class, "login log string is:>>>"+logString);
	                		if(StringUtils.isNotBlank(logString) && logString.trim().endsWith(":~#")){
	                			LOG.INFO(IPMITool.class, "login success:>>> verified");
	                			break;
	                		}
						} finally {
							if (null != process3) {
								try {
									process3.destroy();
								} catch (Exception e) {
									//ignore
								}
							}
							if(null != process4) {
								try {
									process4.destroy();
								} catch (Exception e) {
									//ignore
								}
							}
					
						}
	        			
	        		}else if(StringUtils.isNotBlank(logString) && logString.trim().endsWith("#")) {
            			LOG.INFO(IPMITool.class, "already logged in:>>> verified");
            			break;
	        			
	        		}else{
	        			Process process2 = null;
	        			try {
	        				//String[] cmd2 = { "bash","-c" ,"screen -S test_"+logFile+" -p 0 -X stuff '^C^M'" };
	        				String[] cmd2 = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" C-c Enter" };
		                	ProcessBuilder pb2 = new ProcessBuilder(cmd2);
		                	pb2.directory(ipmiScripts);            		
		            		process2 = pb2.start();
		            		Thread.sleep(1000);
						} finally {
							if (null != process2) {
								try {
									process2.destroy();
								} catch (Exception ignore) {
									//ignore
								}
							}
						}
	        			
	        		}
        		}        		
        		c--;        		
    		}
    		c = 5;
    		while(c>0){
        		File log =  new File(appWorkPath+"/logs/"+logFile);
        		if(log.exists()){        		
	        		String logString = FileUtils.readFileToString(log, "utf-8");
            		LOG.DEBUG(IPMITool.class, "login log:>>> "+logString);
            		if(StringUtils.isNotBlank(logString) && logString.trim().endsWith("#")){
            			Process process5 = null;
            			try {
            				LOG.INFO(IPMITool.class, "login success:>>> verified");                			
                			//String[] cmd5 = { "bash","-c" ," screen -S test_"+logFile+" -p 0 -X stuff '"+exeCommand+"^M'" };
                			String[] cmd5 = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" \""+exeCommand+"\" Enter" };
                            ProcessBuilder pb5 = new ProcessBuilder(cmd5);
                            pb5.directory(ipmiScripts);
                            process5 = pb5.start();
                            Thread.sleep(1000);
                            LOG.INFO(IPMITool.class, logFile+">>> login log enter exe command:>>>"+cmd5[2]);
                            break;
						} finally {
							if (null != process5) {
								try {
									process5.destroy();
								} catch (Exception ignore) {
									// ignore
								}
								
							}
						}
            			
            			
            		}else {
            			Process process2 = null;
	        			try {
	        				//String[] cmd2 = { "bash","-c" ,"screen -S test_"+logFile+" -p 0 -X stuff '^M'" };    
	        				String[] cmd2 = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" 'root' Enter" };
		                	ProcessBuilder pb2 = new ProcessBuilder(cmd2);
		                	pb2.directory(ipmiScripts);            		
		            		process2 = pb2.start();
		            		Thread.sleep(1000);
						} finally {
							if (null != process2) {
								try {
									process2.destroy();
								} catch (Exception ignore) {
									//ignore
								}
							}
						}
            		}
        		}
        		Thread.sleep(5000);  
        		c--;
    		}
    		
            return process!=null;
	    } catch (Exception ex) {            
	        LOG.INFO(IPMITool.class, "solExecASyncLogin failure: " + 
	            " Error: " + 
	            (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
	    } finally {
	    	if (null != process) {
	    		try {
					process.destroy();
				} catch (Exception ignore) {
					//ignore
				}
	    	}
		}
	    return false;
	}

	public static String solExec(final String command, int timeout) {
		
		Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
       
        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                	Process process = null;
                	try {
                		String[] cmd = { "bash","-c" ,"timeout " + (timeout+5) +" ../"+command };
                    	ProcessBuilder pb = new ProcessBuilder(cmd);
                    	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
                    	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
                    	if (!ipmiScripts.exists()) {
                    		LOG.DEBUG(this, "Scripts could not be found at " + PaasContext.getHome()+scriptsHome);
                    		LOG.DEBUG(this, "Looking for scripts at - " + PaasContext.getHome()+"/../"+scriptsHome);
                    		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
                    	}
                		pb.directory(ipmiScripts);
                		process = pb.start();
                		try {
                			Counters.IPMIRequests.increment();
                		}catch(Exception ignore) {}
                        InputStream is = process.getInputStream();
                        InputStreamReader isr = new InputStreamReader(is);
                        BufferedReader br = new BufferedReader(isr);
                        String temp;
                        StringBuilder response = new StringBuilder();
                        while ((temp = br.readLine()) != null) {
                            response.append(temp+"\n");
                        }
                        LOG.DEBUG(IPMITool.class, "Local ipmitool execution output: " + response.toString());
                        try {
                            int exitValue = process.waitFor();
                            LOG.INFO(IPMITool.class, "Exit Value for command "+command+" is " + exitValue);
                        } catch (InterruptedException e) {
                            //ignore
                        }
                        return response.toString();
					} finally {
						if (null != process) {
							try {
								process.destroy();
							} catch (Exception ignore) {
								//ignore
							}
						}
					}
                    
                }
            });
            String resp = future.get(timeout, TimeUnit.SECONDS);
            if (resp == null || StringUtils.isBlank(resp)) {
            	    LOG.DEBUG(IPMITool.class, "No response from Local IPMI Tool : " + command);
                return "No response from Local IPMI Tool";
            }

            LOG.INFO(IPMITool.class, "Local IPMI Tool response [" + command + "]: " + resp.toString());
            return resp;
        } catch (Exception ex) {
            String error = " Error: " + ex.toString();
            if (error.indexOf("TimeoutException") > 0) {
                error = " Error: Local IPMI timed out after " + timeout + " sec (ILOM lan issue!)";
            } else if (ex.getCause() != null) {
                error = ex.getCause().getMessage();
            }
            LOG.INFO(IPMITool.class, "Local IPMI tool failure: " + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            return "Error checking status: " + error;
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        } 
	}

	public static Process openSolActivateSession(String lomIp){
		final String command = "ipmitool -I lanplus "+
				" -U " + PaasContext.getProperty("ipmi.username") +
				" -P '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomIp)+
				"' -H "+lomIp +" sol activate";
		Process process = null;
		try {
			String[] cmd = { "bash","-c" ,"timeout 600 "+"../"+command};
			ProcessBuilder pb = new ProcessBuilder(cmd);
			String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
			File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
			if (!ipmiScripts.exists()) {
				LOG.DEBUG(null, "Scripts could not be found at " + PaasContext.getHome()+scriptsHome);
				LOG.DEBUG(null, "Looking for scripts at - " + PaasContext.getHome()+"/../"+scriptsHome);
				ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
			}
			pb.directory(ipmiScripts);
			process = pb.start();
			try {
				Counters.IPMIRequests.increment();
			}catch(Exception ignore) {}
			return process;
		} catch (Exception ex) {
			LOG.INFO(IPMITool.class, "Command execution failed: " + (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
			return null;
		}
	}


	public static String deleteLog(final String logname , int timeout) {
		
		Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

        final String command = "rm "+appWorkPath+"/logs/"+logname;
       
        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                	Process process = null;
                	try {
                		String[] cmd = { "bash","-c" , command};
                    	ProcessBuilder pb = new ProcessBuilder(cmd);
                    	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
                    	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
                    	
                    	if (!ipmiScripts.exists()) {
                    		LOG.DEBUG(this, "Scripts could not be found at " + PaasContext.getHome()+scriptsHome);
                    		LOG.DEBUG(this, "Looking for scripts at - " + PaasContext.getHome()+"/.."+scriptsHome);
                    		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
                    	}
                		pb.directory(ipmiScripts);
                		process = pb.start();
                        InputStream is = process.getInputStream();
                        InputStreamReader isr = new InputStreamReader(is);
                        BufferedReader br = new BufferedReader(isr);
                        String temp;
                        StringBuilder response = new StringBuilder();
                        while ((temp = br.readLine()) != null) {
                            response.append(temp+"\n");
                        }
                        LOG.INFO(IPMITool.class, "Command execution output: " + response.toString());
                        try {
                            int exitValue = process.waitFor();
                            LOG.INFO(IPMITool.class, "Exit Value for command "+command+" is " + exitValue);
                            if(StringUtils.isBlank(response.toString())){
                            	response.append("Exit Value for command "+command+" is " + exitValue);
                            }
                        } catch (InterruptedException e) {
                            //ignore
                        }
                        
                        return response.toString();
					} finally {
						if (null != process) {
							try {
								process.destroy();
							} catch (Exception ignore) {
								// ignore
							}
						}
					}
                    
                }
            });
            String resp = future.get(timeout, TimeUnit.SECONDS);
            if (resp == null || StringUtils.isBlank(resp)) {
                return "No response for command: " + command;
            }

            LOG.DEBUG(IPMITool.class, "Reponse for command: [" + command + "]: " + resp.toString());
            return resp;
        } catch (Exception ex) {
            String error = " Error: " + ex.toString();
            
            LOG.INFO(IPMITool.class, "Command execution failed: " + (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            return "Error performing command: " + command + error;
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        } 
	}

}
