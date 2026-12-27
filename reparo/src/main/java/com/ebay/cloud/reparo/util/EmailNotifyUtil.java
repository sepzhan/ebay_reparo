package com.ebay.cloud.reparo.util;

import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;


public class EmailNotifyUtil {

    public static String getEmail(final String appserviceid, final String appname) {
        Entity entity = new Entity(appserviceid, "", appname);
        return getEmail(entity, appserviceid, false);
    }
    
    public static String getEmail(Entity vm, String odbid, boolean isV3) {
        try {
            if (StringUtils.isBlank(odbid) || isVMEmailBlacklisted(vm)) {
                return null;
            }
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            stateApp.escalationInfo(vm, odbid);
            String emailNotify = "";
            if (vm.contains(StateConstants.USERID) && 
                StringUtils.isNotBlank(vm.get(StateConstants.USERID))) {
                if (vm.get(StateConstants.USERID).indexOf("@") < 0) {
                    emailNotify += vm.get(StateConstants.USERID) + 
                        PaasContext.getProperty("ctx.mail.signature");
                } else {
                    emailNotify += vm.get(StateConstants.USERID);
                }
            }

            if (vm.contains(StateConstants.TEAMDL) && 
                StringUtils.isNotBlank(vm.get(StateConstants.TEAMDL))) {
                if (!StringUtils.isBlank(emailNotify)) {
                    emailNotify += ",";
                }
                String teamDL = vm.get(StateConstants.TEAMDL);
                LOG.INFO(EmailNotifyUtil.class, "teamDL for app "+odbid+" is : "+teamDL);
                if(StringUtils.containsIgnoreCase(teamDL, "<") && StringUtils.containsIgnoreCase(teamDL, ">")){
                	teamDL = teamDL.substring(teamDL.indexOf("<")+1, teamDL.lastIndexOf(">"));
                	LOG.INFO(EmailNotifyUtil.class, "retrieved dl inside <> :"+teamDL);
                	if(StringUtils.isNotBlank(teamDL)){
                		teamDL = teamDL.trim();
                	}else{
                		teamDL = vm.get(StateConstants.TEAMDL);
                	}
                }
                
                if(StringUtils.containsIgnoreCase(teamDL, "DL-eBay-Chocolate-GC")){
                	teamDL = PaasContext.getProperty("cholocate.dl.member", "fechen@ebay.com,weibdai@ebay.com,jialili1@ebay.com,xiangli4@ebay.com,yliu29@ebay.com,huiclu@ebay.com,yimeng@ebay.com,shuangxu@ebay.com,yiryuan@ebay.com");
                }
                if (teamDL.indexOf("@") < 0) {
                    emailNotify += (teamDL + PaasContext.getProperty("ctx.mail.signature"));
                } else {
                    emailNotify += teamDL;
                }
                
            }

            vm.set("odbMoName",
                    vm.contains(StateConstants.IP) ? vm.get(StateConstants.IP)
                            : vm.get(StateConstants.IPADDRESS));
            if (PaasContext.getBooleanProperty("email.account.enable", false)) {
                if (!StateServer.getInstance().useCMS(StateServer.SOURCE.DEFAULT)) {
                    StateServer.getInstance().accountInfo(vm, StateServer.SOURCE.DEFAULT);
                }
                if (!StringUtils.isBlank(vm.get(StateConstants.ACCOUNT_DL))) {
                    if (!StringUtils.isBlank(emailNotify)) {
                        emailNotify += ",";
                    }
                    emailNotify += vm.get(StateConstants.ACCOUNT_DL)
                            + PaasContext.getProperty("ctx.mail.signature");
                }
            }
            
            if (isV3 && 
                !StringUtils.isBlank(PaasContext.getProperty("claw.flexup.email.cc"))) {
                if (!StringUtils.isBlank(emailNotify)) {
                    emailNotify += ",";
                }
                emailNotify += PaasContext.getProperty("claw.flexup.email.cc");
            }
            return emailNotify.toString();
        } catch (Exception e) {
            LOG.WARN(
                    EmailNotifyUtil.class,
                    "Exception occured while getting the escalation info:"
                            + vm.get(StateConstants.ODB_ID));
        }
        return null;
    }
    
    public static boolean sendEmail(String emailto, String emailCC, String emailBCC, Entity vm, 
            final String jobid, final String appName, final String postFlexupMsg, final String subject, final String template) {
        if (StringUtils.isBlank(emailto)) {
            return false;
        }
        try {
            Map<String, String> properties = new HashMap<String, String>();
            properties.putAll(PaasContext.getProperties());
            properties.put("fqdn", vm.get(StateConstants.HOSTNAME));
            properties.put("ipaddress", vm.contains(StateConstants.IP) ? 
                vm.get(StateConstants.IP): vm.get(StateConstants.IPADDRESS));
            properties.put("accountName", vm.get(StateConstants.ACCOUNT_ODB_ID) + " / " +
                vm.get(StateConstants.ACCOUNT_LABEL) + " / " + 
                vm.get(StateConstants.ACCOUNT_DL));
            if (StringUtils.isNotBlank(appName)) {
                properties.put("appName", appName);  
            }
            if (StringUtils.isNotBlank(postFlexupMsg)) {
                properties.put("appType", postFlexupMsg);
            }
            properties.put("jobid", jobid==null?"":jobid);    
            String content = PropertyExpander.expandFile(PaasContext.getHome() + 
                    template, properties);
            
            EmailClient.getInstance().sendHTML(subject, 
                content, emailto, emailCC, emailBCC);
            return true;
        } catch (Exception e) {
            LOG.ERROR(EmailNotifyUtil.class, "Email notification error:"+vm.get(StateConstants.HOSTNAME)+" "+e.getMessage());
            return false;
        }
    }
    
    public static boolean sendOneEmailPerApp(String emailto, String cc, String bcc, String fqdns, final String jobid, final String appName, 
            final String postFlexupMsg, final String subject, final String template) {
        if (StringUtils.isBlank(emailto)) {
            return false;
        }
        try {
            Map<String, String> properties = new HashMap<String, String>();
            properties.putAll(PaasContext.getProperties());
            properties.put("fqdnips", fqdns);
            if (StringUtils.isNotBlank(appName)) {
                properties.put("appName", appName);  
            }
            if (StringUtils.isNotBlank(postFlexupMsg)) {
                properties.put("appType", postFlexupMsg);
            }
            properties.put("jobid", jobid);    
            String content = PropertyExpander.expandFile(PaasContext.getHome() + 
                    template, properties);
            
            EmailClient.getInstance().sendHTML(subject, content, emailto, cc, bcc);
            return true;
        } catch (Exception e) {
            LOG.ERROR(EmailNotifyUtil.class, "Email notification error for :"+fqdns+" "+e.getMessage());
            return false;
        }
    }
    
    private static boolean isVMEmailBlacklisted(Entity vm) {
        if (StateServerUtil.ASSETSTATUS.cache.toString().equalsIgnoreCase(vm.get(StateConstants.ASSETSTATUS))) {
            return true;
        }
        return false;
    }
    
    public static String getCommaSeparateEmails(String tempProjectMembers){
    	String mailSurfix = PaasContext.getProperty("ctx.mail.signature");
    	String[] tempArr = null;
    	if (tempProjectMembers != null && tempProjectMembers.length() > 0) {
			StringBuffer projectMembersBuf = new StringBuffer();
			if (tempProjectMembers.indexOf(";") > 0) {
				tempArr = tempProjectMembers.split(";");
			} else {
				tempArr = tempProjectMembers.split(",");
			}
			int j = 0;
			for (String add : tempArr) {
				if (add.indexOf("@") < 0) {
					projectMembersBuf.append(add).append(mailSurfix);
				} else {
					projectMembersBuf.append(add);
				}
				if (++j < tempArr.length) {
					projectMembersBuf.append(",");
				}
			}
			return projectMembersBuf.toString();
		}
    	return null;
    }
}
