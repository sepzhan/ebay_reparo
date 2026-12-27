package com.ebay.cloud.reparo.fqdn;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import nl.flotsam.xeger.Xeger;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class FQDNManager {
    public static final int COUNTER = PaasContext.getIntProperty("fqdnservice.regex.maxTries", 100);
    
    private static FQDNManager s_instance;
	private static Initializable s_initializable = null;
	private volatile long m_lastDnsDomains = 0;
    private volatile Set<String> m_dnsDomains = null;
    private static final String regex = "[0-9]{1}[a-z]{3}-sp";
    private Object dnsDomainsUpdateLock = new Object();

	public static FQDNManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(DnsClient.class, Thread.currentThread().getStackTrace(),
					"FQDNManager is not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(FQDNManager fqdnService) {
		s_instance = fqdnService;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new FQDNManager();
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public FQDNManager() {
		LOG.INFO(this, "FQDNManager initialized.");
	}
	
	@Deprecated
	public String generateFQDN(TaskStatusData task,List<String> bubbles,String macBubble,String domainname,String user) throws Exception{
		task.updateStatus(JobStatusEnum.EXECUTING, "generate fqdn by bubbles "+StringUtils.join(bubbles, ";")+" and mac bubble is: "+macBubble);
		
		if (StringUtils.isBlank(domainname)) {
			String domainnameMsg = "domainname cannot be null";
			LOG.ERROR(this, domainnameMsg);
				throw new Exception(domainnameMsg);
		}
           
        //validate domainname
        if (!isDomainNameValid(domainname)) {
              throw new Exception("Not a valid domainname - "+domainname);
        }
        String fqdn = null;
        String hostname = macBubble+"c-"+regex;
        String xegerHostName = getHostnameFromRegexp(hostname);
        
        //generate customhostname
        if (xegerHostName.equalsIgnoreCase(hostname)) {
        	task.updateStatus(JobStatusEnum.EXECUTING, "customer generate result "+xegerHostName);
            fqdn = hostname+"."+domainname;
            if (!isFqdnUnique(fqdn, hostname, domainname)) {
            	throw new Exception("FQDN already exists - "+fqdn);
            }    
        } else {
        	int counter = COUNTER;
            while(counter > 0) {
            	List<String> fqdnList = new ArrayList<>();
            	List<String> hostNameList = new ArrayList<>();
                if(StringUtils.isNotBlank(xegerHostName)){
                	  hostNameList.add(xegerHostName);
                      fqdn = xegerHostName+"."+domainname;
                      fqdnList.add(fqdn);
                      String hostNameSuffix = xegerHostName.substring(xegerHostName.indexOf("c-"));
                      for(String bubble : bubbles){
                      	if(StringUtils.equalsIgnoreCase(bubble, macBubble)){
                      		continue;
                      	}
                      	String xegerHostNameForOtherBubble = bubble+hostNameSuffix;
                      	hostNameList.add(xegerHostNameForOtherBubble);
                      	String fqdnGenerated =  xegerHostNameForOtherBubble+"."+domainname;
                      	fqdnList.add(fqdnGenerated);
                      }
                      
                      if(isFqdnUnique(fqdnList, hostNameList, domainname)){
                    	  return fqdn;
                      	
                      }
                }
                
                counter--;
                if(counter == 1){
                	  task.updateStatus(JobStatusEnum.EXECUTING, "generate count reach threshold "+counter);
                      throw new Exception("Failed: to generate unique fqdn please modify the REGEXP - "+hostname);
                }
                xegerHostName = getHostnameFromRegexp(hostname);
            }
        }
		return fqdn;
		
	}
	
	public String generateFQDN(String hostname, String domainname, String user, boolean mayExist) 
        throws Exception {
        String fqdn = null;
        if (StringUtils.isBlank(hostname)) {
		    String hostnameMsg = "hostname cannot be null";
			LOG.ERROR(this,  hostnameMsg);
				throw new Exception(hostnameMsg);
		}
		if (StringUtils.isBlank(domainname)) {
			String domainnameMsg = "domainname cannot be null";
			LOG.ERROR(this, domainnameMsg);
				throw new Exception(domainnameMsg);
		}
           
        //validate domainname
        if (!isDomainNameValid(domainname)) {
              throw new Exception("Not a valid domainname - "+domainname);
        }
        
        //generate fqdn (unless it already exists and that's permitted)
        if (mayExist) {
            fqdn = hostname+"."+domainname;
            if (isFqdnExists(fqdn, hostname, domainname)) {
                return fqdn;
            }
        }

        fqdn = getValidFqdn(hostname, domainname);
        
     /*   if (fqdn == null) {//do i need to add this check.
        	return null;
        }

        //update db
        try {
        	StateUpdate.addFqdn(fqdn, user);
        } catch(Exception e) {
        	String msg = "Error adding Fqdn to ODB - "+ fqdn + e.getMessage();
        	LOG.ERROR(this, e, msg);
        	throw new Exception(msg);
        }*/
       
        return fqdn;
	}
	
	/**
	 * @param fqdn
	 * @param lomip
	 * @param user
	 * @return
	 * @throws Exception
	 */
	public boolean deleteFqdn(String fqdn, String lomip, String user) throws Exception {
		if (StringUtils.isBlank(fqdn)) {
			LOG.DEBUG(this, "Malformed delete fqdn request, missing fqdn - " + fqdn);
	        return false;
	    }
		try{
			StateDelete.removeFqdn(fqdn, lomip, user);
			return true;
		} catch(Exception e) {
			String msg = "Error deleting Fqdn from ODB - " +fqdn  +e.getMessage();
			LOG.ERROR(this, e, msg);
            throw new Exception(msg);
		}
	}
	
	public String getValidFqdn(String hostname, String domainname) throws Exception {
		String fqdn = null;
		//differentiate request for regular expression or customhostname
        String xegerHostName = getHostnameFromRegexp(hostname);
                  
        //generate customhostname
        if (xegerHostName.equalsIgnoreCase(hostname)) {
            fqdn = hostname+"."+domainname;
            if (!isFqdnUnique(fqdn, hostname, domainname)) {
            	throw new Exception("FQDN already exists - "+fqdn);
            }    
        } else {
        	int counter = COUNTER;
            while(counter > 0) {
                if(xegerHostName != null){
                      fqdn = xegerHostName+"."+domainname;
                }
                                       
                if (isFqdnUnique(fqdn, xegerHostName, domainname) == true) {
                      break;
                }
                counter--;
                if(counter == 1){
                      throw new Exception("Failed: to generate unique fqdn please modify the REGEXP - "+hostname);
                }
                xegerHostName = getHostnameFromRegexp(hostname);
            }
        }
		
		return fqdn;
	}
	/**
	 * determine whether fqdn exists in CMS
	 * @param fqdn
	 * @return
	 */
	public boolean fqdnExists(String fqdn) {
		List<Entity> fqdnList = StateServer.getInstance().searchFqdn(fqdn, StateServer.SOURCE.DEFAULT);
        if (fqdnList != null && fqdnList.size() > 0) {
        	return true;
        }
        return false;	
	}
	
	public String getHostnameFromRegexp(String regExp) throws Exception {
    	Xeger generator = new Xeger(regExp);
        String hostname = generator.generate();
        
        return hostname;
	}
	
    
    public boolean isDomainNameValid(String domainname) { 
    	Set<String> validDomainnames = loadDnsDomain(false);
    	return validDomainnames.contains(domainname);
    }
    
    public Set<String> loadDnsDomain(boolean forceReload) {
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        
        synchronized (dnsDomainsUpdateLock) {
            if (m_dnsDomains == null || 
                    forceReload ||
                    m_lastDnsDomains + PaasContext.getIntProperty("dnsdomain.details.timeout", 100800) < now) {
                    try {
                        Set<String> entities = DnsClient.getInstance().dnsDomainNames();
                        if (entities.size() > 0) {
                            m_dnsDomains = entities;
                            m_lastDnsDomains = now;
                            LOG.DEBUG(this, "DNS Domainnames loaded: " + entities.size());
                        }                
                    } catch (Exception e) {
                        LOG.ERROR(this, "Error Retrieving DNS Domain Details from ODB " +  e.getMessage());
                    }
                }
            
            return m_dnsDomains;
        }

    }
    
    public boolean isFqdnUnique(List<String> fqdns,List<String> hosts,String domainname){
    	try {
    		if(null == fqdns || fqdns.isEmpty()) {
        		LOG.ERROR(this, "isFqdnUnique double check - fqdn cannot be null");
        		return false;
        	}
        	DnsClient client = DnsClient.getInstance();
        	for(String fqdn : fqdns){
        		if (fqdn.length() > PaasContext.getIntProperty("fqdnservice.fqdn.max", 60)) {
        		    LOG.ERROR(this, "isFqdnUnique double check - fqdn too long "+fqdn);
        	        return false;
        	    }
        		if (fqdnExists(fqdn)) {
    		    	   LOG.ERROR(this, "isFqdnUnique double check- fqdn already existis in DB");
    		           return false;
    		    }
        		
        	}
        	for(String host : hosts){
        		if (!client.isFQDNUniqueInDNS(host, domainname)) {
     	           LOG.ERROR(this, "isFqdnUnique double check - fqdn already exists in DNS");
     	           return false;
     	        }
        	}
        	return true;
		} catch (Exception e) {
			LOG.ERROR(this, e, "isFqdnUnique double check error");
			return false;
		}
    	
    	
    }
   
    public boolean isFqdnUnique(String fqdn, String hostname,
        String domainname) {
	    DnsClient client = DnsClient.getInstance();
	   
	    if (StringUtils.isBlank(fqdn)) {
			LOG.ERROR(this, "isFqdnUnique - fqdn cannot be null : "+fqdn);
			return false;
		}
	 
	    if (fqdn.length() > PaasContext.getIntProperty("fqdnservice.fqdn.max", 50)) {
		    LOG.ERROR(this, "isFqdnUnique - fqdn too long "+fqdn);
	        return false;
	    }
	
	    try {
	        if (fqdnExists(fqdn)) {
	    	   LOG.ERROR(this, "isFqdnUnique - fqdn already existis in DB");
	           return false;
	        }
	
	        if (!client.isFQDNUniqueInDNS(hostname, domainname)) {
	           LOG.ERROR(this, "isFqdnUnique - fqdn already exists in DNS");
	           return false;
	        }
	     } catch (Exception e) {
	    	 LOG.ERROR(this, e.getMessage());
	    	 return false; 
	     }

     return true;
    }   

    
    public boolean isFqdnExists(String fqdn, String hostname,
        String domainname) {
        DnsClient client = DnsClient.getInstance();
	   
	    if (StringUtils.isBlank(fqdn)) {
			LOG.ERROR(this, "isFqdnExists - fqdn cannot be null : "+fqdn);
			return false;
		}
	 
	    if (fqdn.length() > PaasContext.getIntProperty("fqdnservice.fqdn.max", 50)) {
		    LOG.ERROR(this, "isFqdnExists - fqdn too long "+fqdn);
	        return false;
	    }
	
	    try {
	        if (fqdnExists(fqdn)) {
	    	   LOG.DEBUG(this, "isFqdnExists - fqdn in DB");
	           return true;
	        }
	
	     } catch (Exception e) {
	    	 LOG.ERROR(this, e.getMessage());
	     }
         return false; 
    }
}
