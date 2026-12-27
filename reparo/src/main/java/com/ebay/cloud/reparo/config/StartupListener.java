package com.ebay.cloud.reparo.config;

import com.ebay.cloud.reparo.auth.LocalDpopTokenProvider;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.ElasticSearchClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.platform.security.trustfabric.client.TfTokenClientFactory;
import com.ebay.platform.security.trustfabric.client.common.Realm;
import com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporterBuilder;
import io.opentelemetry.sdk.logs.LogRecordProcessor;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.SdkLoggerProviderBuilder;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessorBuilder;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.resources.Resource;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.ipmi.IPMITool;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.RackAZMapUtil;

import javax.servlet.ServletContext;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;

import org.apache.commons.lang3.StringUtils;
import org.monstor.client.MonstorConfigManager;
import org.monstor.client.RequestFactory;
import org.monstor.client.config.EventsConfigBean;
import org.monstor.client.config.FountConfig;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.common.Options;
import org.monstor.client.operations.common.ReadConsistency;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class StartupListener implements ServletContextListener {

    public void contextInitialized(ServletContextEvent servletContextEvent) {
        LOG.INFO(this, "Service starting up: " + new Date());
        ServletContext servletContext = servletContextEvent.getServletContext();                       
        try {
            PaasContext.init(servletContext.getRealPath("/"));
            servletContext.setAttribute("PaasContext", PaasContext.getReference());
			TomcatJmxMonitor.start();
			if (PaasContext.isDev() && "1".equals(PaasContext.getBuildId())) {
				try {
					LocalDpopTokenProvider.initializeDefault();
				} catch (Exception e) {
					LOG.ERROR(this, e, "Local DPoP initialization failed; server startup will continue. "
							+ "Local DPoP authentication is unavailable.");
				}
			}
            
        } catch (Exception e) {
            servletContext.log("Couldn't create Service Context: " + e.getMessage());
            LOG.ERROR(this, e, "Failure in Service Context ...");
            throw new RuntimeException(e);
        }
        if(PaasContext.getBooleanProperty("nudata.enable", false)) {
        	LOG.INFO(this, "CRONUSAPP_HOME>>>"+System.getProperty("CRONUSAPP_HOME"));
        	boolean result = false;
        	int retry = 1;
        	while (retry>0) {
		        Future<Boolean> future = null;
		        final ExecutorService executor = PaasContext.newSingleThreadExecutor(3000);
		        try {
		            future = executor.submit(new Callable<Boolean>() {
		                public Boolean call() throws Exception {
		                	try {
		        	        	String appName = "reparotess";
		        	        	String realm = Realm.DEV.toString();
		        	        	String logicalHost = "monstor-featurelease";
		        	        	System.setProperty("POOL_NAME", appName);
		        	        	
		        	        	if (PaasContext.isProduction()) {
		        	        		// DB environment:  staging, feature, lpsan, prod or sandbox
		        	        		System.setProperty("DB_ENV", "prod");
		        	        		// Pool type:  dev, feature, staging, or production
		        	        		System.setProperty("POOL_TYPE", "production");
		        	        		realm = Realm.PRODUCTION.toString();
		        	        		logicalHost = "monstor-mptp";
		        	        		TfTokenClientFactory.initialize(appName, realm);
			        				FountConfig config = new FountConfig(logicalHost);
			        				config.setRegion("NA");
			        				config.setMaxInboundResponseSizeLimit(100*1024*1024);
			        				MonstorConfigManager.setDefaultConfig(config);
			        				MonstorConfigManager.init();
		        	        	}else if (PaasContext.isDev()) {
		        	        	    TfTokenClientFactory.initialize(appName, realm);
		        	        	    FountConfig fountConfig = new FountConfig("monstor-mptp");
		        	        	    fountConfig.setRegion("NA");
		        	        	    fountConfig.setMaxInboundResponseSizeLimit(335544320); // 32MB
		        	        	    EventsConfigBean eventsBean = new EventsConfigBean();
		        	        	    eventsBean.setEnable(false);
		        	        	    MonstorConfigManager.setDefaultConfig(eventsBean, fountConfig);
		        	        	    MonstorConfigManager.init();
		        	        	}else {
		        	        		System.setProperty("DB_ENV", "staging");
		        	        		System.setProperty("POOL_TYPE", "staging");
		        	        		realm = Realm.STAGING.toString();
		        	        		TfTokenClientFactory.initialize(appName, realm);
			        				FountConfig config = new FountConfig(logicalHost);
			        				config.setRegion("NA");
			        				config.setMaxInboundResponseSizeLimit(100*1024*1024);
			        				MonstorConfigManager.setDefaultConfig(config);
			        				MonstorConfigManager.init();
		        	        	}
		        				
		        				
		        				
		        				RequestFactory fac = RequestFactory.of(PaasContext.getProperty("reparo.nudoc.cluster", "Reparocluster"));
		        				Filter filter = FilterFactory.createFilter("clusterName", Condition.PATTERN_MATCH, "^.*reparo");
		        				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000));
		        				QueryResponse response = req.execute();
		        				int result = response.getDocuments().size();
		        				LOG.INFO(this, "Nudoc read success on "+realm +" with result "+result);		        				
		        				return true;
		        	        }catch(Throwable e) {
		        	        	LOG.ERROR(this, e, "Failure Init Nudata client>>>"+e.getMessage());
		        	        }
		                	return false;
		                }
		            });
		            result = future.get(20, TimeUnit.SECONDS);
		        } catch (Throwable e) {
		        	LOG.ERROR(this, e, "Failure Init Nudata client>>>"+e.getMessage());
		        } finally {
		            if (future != null && !future.isDone()) {
		                future.cancel(true);
		            }
		            executor.shutdownNow();
		        }
		        if(result) {
		        	break;
		        }else {
		        	retry--;
		        	if(retry>0) {
			        	try {
			        		Thread.sleep(5000);
			        	}catch(Exception ignore) {}
		        	}
		        }
	        
        	}	        
        }
        Process process = null;
        if (PaasContext.isStaging()) {
	    	try {
	    		String[] cmd = { "bash","-c" ,"cd ..; timeout 10 cp -rf /usr/bin/ipmitool ./" };
	    		ProcessBuilder pb = new ProcessBuilder(cmd);
	    		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
	    		File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	        	if (!ipmiScripts.exists()) {
	        		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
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
	            br.close();
	            is = process.getErrorStream();
	            isr = new InputStreamReader(is);
	            br = new BufferedReader(isr);
	            
	            while ((temp = br.readLine()) != null) {
	                response.append(temp+"\n");
	            }
	            br.close();
	            try {
	                int exitValue = process.waitFor();                
	                LOG.INFO(this, "Service starting up installation log: " + ipmiScripts+" >>> "+exitValue+" >>> "+response);
	            } catch (InterruptedException e) {
	                //ignore
	            }     
	            
			} catch(Exception ignore){}
	    	finally {
				if (null != process) {
					try {
						process.destroy();
					} catch (Exception ignore) {
						// ignore
					}
				}
			}
        }
        
        if (PaasContext.isStaging() && !StringUtils.equalsIgnoreCase(System.getProperty("reparotess-stg-tessdev"), "true")) {
	    	try {
	    		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
	    		File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	        	if (!ipmiScripts.exists()) {
	        		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
	        	}
	        	String url = "http://"+PaasContext.getHostname()+":8080";
	        	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");
	        	File overrides = new File(appWorkPath+"/reparo.overrides");
	        	if(!overrides.exists()) {
		        	String[] cmd = { "bash","-c" ,"cd ..; timeout 10 echo \"reparo.uri = "+url+"\" > "+appWorkPath+"/reparo.overrides" };
		    		ProcessBuilder pb = new ProcessBuilder(cmd);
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
		            br.close();
		            is = process.getErrorStream();
		            isr = new InputStreamReader(is);
		            br = new BufferedReader(isr);
		            
		            while ((temp = br.readLine()) != null) {
		                response.append(temp+"\n");
		            }
		            br.close();
		            try {
		                int exitValue = process.waitFor();                
		                LOG.INFO(this, "Service starting up create reparo.overrides log>>> " + exitValue+" >>> "+response);
		            } catch (InterruptedException e) {
		                //ignore
		            }   
	        	}else {
	        		LOG.INFO(this, "Service starting up skip create reparo.overrides as already exists");
	        	}
	            
			} catch(Exception ignore){}
        }
    	if (PaasContext.isProduction()) {
	    	try {
	    		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
	    		File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	        	if (!ipmiScripts.exists()) {
	        		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
	        	}
	        	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");
	        	File overrides = new File(appWorkPath+"/reparo.overrides");
	        	if(!overrides.exists()) {
		        	String[] cmd = { "bash","-c" ,"cd ..; timeout 10 cp -rf ./reparo.overrides "+appWorkPath+"/" };
		    		ProcessBuilder pb = new ProcessBuilder(cmd);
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
		            br.close();
		            is = process.getErrorStream();
		            isr = new InputStreamReader(is);
		            br = new BufferedReader(isr);
		            
		            while ((temp = br.readLine()) != null) {
		                response.append(temp+"\n");
		            }
		            br.close();
		            try {
		                int exitValue = process.waitFor();                
		                LOG.INFO(this, "Service starting up cp reparo.overrides log: " + ipmiScripts+" >>> "+exitValue+" >>> "+response);
		            } catch (InterruptedException e) {
		                //ignore
		            }   
	        	}else {
	        		LOG.INFO(this, "Service starting up skip cp default reparo.overrides as already exists");
	        	}
	        	
	        	
	            
			} catch(Exception ignore){}
	    	finally {
				if (null != process) {
					try {
						process.destroy();
					} catch (Exception ignore) {
						// ignore
					}
				}
			}
	    	
	    	try {
	    		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
	    		File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	        	if (!ipmiScripts.exists()) {
	        		ipmiScripts =  new File(PaasContext.getHome()+"/.."+scriptsHome);
	        	}
	        	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");
	        	File identity = new File(appWorkPath+"/identities/reparo.xml");
	        	if(!identity.exists()) {
		        	String[] cmd = { "bash","-c" ,"mkdir -p "+appWorkPath+"/identities/; cd ..; timeout 10 cp -rf ../*tomcat/webapps/ROOT/WEB-INF/classes/config/com/ebay/security/identityprovider/identities/reparo.xml "+appWorkPath+"/identities/" };
		    		ProcessBuilder pb = new ProcessBuilder(cmd);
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
		            br.close();
		            is = process.getErrorStream();
		            isr = new InputStreamReader(is);
		            br = new BufferedReader(isr);
		            
		            while ((temp = br.readLine()) != null) {
		                response.append(temp+"\n");
		            }
		            br.close();
		            try {
		                int exitValue = process.waitFor();                
		                LOG.INFO(this, "Service starting up cp reparo.xml log>>> "+exitValue+" >>> "+response);
		            } catch (InterruptedException e) {
		                //ignore
		            }   
	        	}else {
	        		LOG.INFO(this, "Service starting up skip cp default reparo.xml as already exists");
	        	}
	            
			} catch(Exception ignore){}
	    	finally {
				if (null != process) {
					try {
						process.destroy();
					} catch (Exception ignore) {
						// ignore
					}
				}
			}
	    	
	    	
	    	
	    	try {
	        	File logFoler = new File("/ebay/config/logs");
	        	if(logFoler.exists()) {
		        	String[] cmd = { "bash","-c" ,"rm /ebay/config/logs/10.*; rm /ebay/config/logs/track.log*" };
		    		ProcessBuilder pb = new ProcessBuilder(cmd);
		        	process = pb.start();
		            InputStream is = process.getInputStream();
		            InputStreamReader isr = new InputStreamReader(is);
		            BufferedReader br = new BufferedReader(isr);
		            String temp;
		            StringBuilder response = new StringBuilder();
		            while ((temp = br.readLine()) != null) {
		                response.append(temp+"\n");
		            }
		            br.close();
		            is = process.getErrorStream();
		            isr = new InputStreamReader(is);
		            br = new BufferedReader(isr);
		            
		            while ((temp = br.readLine()) != null) {
		                response.append(temp+"\n");
		            }
		            br.close();
		            try {
		                int exitValue = process.waitFor();                
		                LOG.INFO(this, "startup rm existing reparo pxe log>>> "+exitValue+" >>> "+response);
		            } catch (InterruptedException e) {
		                //ignore
		            }   
	        	}else {
	        		LOG.INFO(this, "log folder not exists");
	        	}
	            
			} catch(Exception ignore){}
	    	finally {
				if (null != process) {
					try {
						process.destroy();
					} catch (Exception ignore) {
						// ignore
					}
				}
			}
	    	
	    	try {
		    	String podName = System.getenv("POD_NAME");
				LOG.INFO(ElasticSearchClient.class, "pod name is "+podName);
				String tfCodeGrant = "/var/run/secrets/trustfabric/trustfabric_" + podName + ".cg";
			    if (new File(tfCodeGrant).exists()) {
			      TrustFabricClientFactory.initialize(new com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory.Request().setGrantFile(tfCodeGrant));
			    } else {
			      TrustFabricClientFactory.initialize(new com.ebay.platform.security.trustfabric.client.core.TrustFabricClientFactory.Request().setAppName("demosvc").setEnvironment("dev"));
			    }
	    	} catch(Exception e){
	    		LOG.ERROR(e, "TrustFabricClientFactory initial error>>>"+e.getMessage());
	    	}
	    	/*
	    	try {
	    		LOG.INFO(this, "startup new db testing>>>start");
	    		List<PSUBlackList> l = DBAccess.queryNewDB(PSUBlackList.class,"select id as id, testcol as type from test limit 1");   
				int r = DBAccess.updateNewDB("update test set testcol='bbb' where id=? ",1);   
				LOG.INFO(this, "startup new db testing>>>"+l.size()+">>>"+r);
	    	}catch(Exception e) {
	    		LOG.ERROR(this, "startup new db error>>>"+e.getMessage());
	    	}*/
    	 }


    }

    public void contextDestroyed(ServletContextEvent servletContextEvent) {
        LOG.INFO(this, "Service shutting down: " + new Date());
        ServletContext servletContext = servletContextEvent.getServletContext();

        try {
			LocalDpopTokenProvider.closeDefault();
			TomcatJmxMonitor.stop();
            PaasContext.shutdown();
            servletContext.removeAttribute("PaasContext");
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure shutting down Service Context...");
        }

        LOG.INFO(this, "Tomcat Server shut down.");
    }
}