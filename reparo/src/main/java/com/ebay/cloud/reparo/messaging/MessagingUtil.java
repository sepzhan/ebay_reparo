package com.ebay.cloud.reparo.messaging;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.EntityUtil;
import org.apache.commons.lang.StringUtils;

import java.net.URLEncoder;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Set;

public class MessagingUtil {

    private static final String SERVICE_URI = PaasContext.getProperty("reparo.uri");

    private final static Pattern IP_REGEX = Pattern.compile("\\d{1,3}(?:\\.\\d{1,3}){3}");
    private final static Pattern ASSET_REGEX = Pattern.compile("ASSET[0-9]{6,10}");
    private final static Pattern RACK_REGEX = Pattern.compile("([A-Z]{3}):[A-Z0-9]{5}:[0-9\\-]{6,7}:[0-9]{2}:[0-9]{2}");
    private final static Pattern RR_REGEX = Pattern.compile("RR-[a-zA-Z\\-]{2,20}");
    private final static Pattern VIEW_REGEX = Pattern.compile("\\[(VIEW[0-9]{1,6}) ([^\\]]*)\\]");
    private final static Pattern FQDN_REGEX = Pattern.compile("[a-zA-Z0-9\\-\\.]{0,61}(\\.ebay\\.com|\\.ebayc3\\.com|\\.paypal\\.com)");
    private final static Pattern APP_REGEX = Pattern.compile("App\\[([^\\]]*)\\]");

    private final static Pattern USER_REGEX = Pattern.compile("user: ([A-Z_a-z]*)");
    private final static Pattern JOB_REGEX = Pattern.compile("[A-Za-z]*Job");
    private final static Pattern REASON_REGEX = Pattern.compile("REASON:([\\[A-Z\\]]*)");
    private final static Pattern MANUFACTURER_REGEX = Pattern.compile("affects ([A-Za-z]*)");
    private final static Pattern FAULT_REGEX = Pattern.compile("Breakfix Faults ([\\[A-Z,\\s\\]]*)");
    private final static Pattern RACKMFG_REGEX = Pattern.compile("mfg: ([A-Za-z]*)");    
    private final static Pattern RACKVALIDSUCCESS_REGEX = Pattern.compile("succeeded ([A-Z:0-9,\\s]*)");
    private final static Pattern RACKVALIDFAIL_REGEX = Pattern.compile("failed ([A-Z:0-9,\\s]*)");
    
    public static String title(final String msg) {
        if (StringUtils.isBlank(msg)) {
            return "n/a";
        }
        int pos = msg.indexOf(" affects");
        if (pos > 0) {
            return msg.substring(0, pos);
        }
        return msg;
    }

    public static String link(final String msg) {
        String fdata = format(msg);
        if (StringUtils.isBlank(fdata)) {
            return "";
        }

        // Return the first link as the primary link of the message
        int head = fdata.indexOf("<a href=\"");
        int tail = fdata.indexOf("\"", head + 9);
        if ((head > 0) && (tail > head)) {
            return fdata.substring(head + 9, tail);
        }
        return "";
    }

    public static String format(final String msg) {
        if (StringUtils.isBlank(msg)) {
            return "";
        }

        String hmsg = go(FQDN_REGEX, msg);
        hmsg = go(IP_REGEX, hmsg);
        hmsg = go(RACK_REGEX, hmsg);
        hmsg = go(ASSET_REGEX, hmsg);
        hmsg = goView(VIEW_REGEX, hmsg);
        hmsg = groupGo("App", APP_REGEX, hmsg);
        return hmsg;
    }

    public static String go(Pattern p, final String msg) {
        StringBuffer buf = new StringBuffer();

        try {
            Matcher matcher = p.matcher(msg);
            while (matcher.find()) {
                final String id = matcher.group();
                matcher.appendReplacement(buf, "<a href=\"" + SERVICE_URI + "/reparo/go/" + 
                    URLEncoder.encode(id, "UTF-8") + "\">" + id + "</a>");
            }
            matcher.appendTail(buf);
        } catch (Exception e) {
            //ignore
        }
        return buf.toString();
    }

    public static String goView(Pattern p, final String msg) {
        String hmsg = msg;
        try {
            Matcher matcher = p.matcher(msg);
            while (matcher.find()) {
                final String id = matcher.group(1);
                final String name = matcher.group(2);
                hmsg = matcher.replaceAll("View <a href=\"" + SERVICE_URI + 
                    "/reparo/go/" + URLEncoder.encode(id, "UTF-8") + "\">" + 
                    name + "</a>");
            }
        } catch (Exception e) {
            //ignore
        }
        return hmsg;
    }

    public static String groupGo(String name, Pattern p, final String msg) {
        String hmsg = msg;
        try {
            Matcher matcher = p.matcher(msg);
            while (matcher.find()) {
                final String list = matcher.group(1);
                Set<String> targets = new HashSet<String>(Arrays.asList(list.split("[\\s,]+")));
                StringBuilder golist = new StringBuilder();
                golist.append(name);
                if (targets.size() > 1) {
                    golist.append('s');
                }
                golist.append(':');
                for (String id : targets) {
                    if (id.startsWith("#")) {
                        id = id.substring(1);
                    }
                    golist.append(" <a href=\"").append(SERVICE_URI).append("/reparo/go/");
                    golist.append(URLEncoder.encode(id, "UTF-8")).append("\">");
                    golist.append(id).append("</a>");
                }
                hmsg = matcher.replaceAll(golist.toString());
            }
        } catch (Exception e) {
            //ignore
        }
        return hmsg;
    }

    public static String affectsRack(final String rackid) {
        StringBuilder affects = new StringBuilder();
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null) {
            Entity entity = sindex.get(rackid, IndexManager.RACK);
            if (entity != null) {
                if (entity.contains(StateConstants.MANUFACTURER)) {
                    affects.append(" ").append(entity.get(StateConstants.MANUFACTURER));
                }
                // Note: Add ReservedResource when part of Typeahead index
                if (!StringUtils.isBlank(entity.get(StateConstants.RACKPROFILE)) &&
                    !BuildIndex.UNKNOWN.equals(entity.get(StateConstants.RACKPROFILE))) {
                    affects.append(" ").append(entity.get(StateConstants.RACKPROFILE));
                }
            }
        }
        return affects.toString();
    }

    public static String affectsAsset(final String assetid, boolean isroot) {
        StringBuilder affects = new StringBuilder();
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null) {
            Entity entity = sindex.get(assetid, IndexManager.ASSET);
            if (entity != null) {
                if (isroot && entity.contains(StateConstants.MANUFACTURER)) {
                    affects.append(" ").append(entity.get(StateConstants.MANUFACTURER));
                }
                affects.append(MessagingUtil.affectsCompute(entity, assetid, isroot));
                EntityResult result = IndexManager.getInstance().search(IndexManager.getInstance().getMaster(), 
                    IndexManager.SERVER, StateConstants.ASSETID, assetid, 1);
                if (result != null && result.getTotalNum() == 1) {
                    affects.append(MessagingUtil.affectsCompute(result.getFirst(), assetid, false));
                }
            }
        }
        return affects.toString();
    }

    public static String affectsServer(final String id, boolean isroot) {
        StringBuilder affects = new StringBuilder();
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null) {
            Entity entity = sindex.get(id, IndexManager.SERVER);
            if (entity != null) {
                affects.append(MessagingUtil.affectsCompute(entity, id, isroot));
                return affects.toString();
            }
            entity = sindex.get(id, IndexManager.VM);
            if (entity != null) {
                affects.append(MessagingUtil.affectsCompute(entity, id, isroot));
                return affects.toString();
            }

            entity = sindex.get(id, IndexManager.INSTANCE);
            if (entity != null) {
                affects.append(MessagingUtil.affectsInstance(entity, id, isroot));
                return affects.toString();
            }
        }
        return affects.toString();
    }

    public static String affectsCompute(Entity e, String id, boolean isroot) {
        StringBuilder affects = new StringBuilder();
        if (e != null) {
            if (isroot) {
                affects.append(" ").append(e.get(StateConstants.CLASS_OF_SERVICE));
                if (e.contains(StateConstants.ASSETID) &&
                    (id == null || !id.equals(e.get(StateConstants.ASSETID)))) {
                    affects.append(" ").append(e.get(StateConstants.ASSETID));
                }
                if (IndexManager.VM.equals(e.getType())) {
                    if (e.contains(StateConstants.OSPROFILE)) {
                        affects.append(" ").append(e.get(StateConstants.OSPROFILE));
                    }
                } else if (!StateConstants.COMPUTETYPE_UNKNOWN.equals(e.get(StateConstants.COMPUTETYPE)) &&
                    !"none".equalsIgnoreCase(e.get(StateConstants.COMPUTETYPE))) {
                    affects.append(" ").append(e.get(StateConstants.COMPUTETYPE));
                }
                if (!BuildIndex.UNKNOWN.equals(e.get(StateConstants.RESERVED_RESOURCE))) {
                    affects.append(" ").append(e.get(StateConstants.RESERVED_RESOURCE));
                }
            }

            if (e.contains(StateConstants.HOSTNAME) &&
                (id == null || !id.equals(e.get(StateConstants.HOSTNAME)))) {
                affects.append(" ").append(e.get(StateConstants.HOSTNAME));
            }

            // Find VMs and expand
            if (IndexManager.SERVER.equals(e.getType()) &&
                StateConstants.COMPUTETYPE_ESX.equalsIgnoreCase(e.get(StateConstants.COMPUTETYPE))) {
                EntityResult result = IndexManager.getInstance().search(IndexManager.getInstance().getMaster(), 
                    IndexManager.VM, StateConstants.SERVERHOSTNAME, e.getName(), 20);
                if (result != null && result.getResult() != null) {
                    Set<String> vms = new HashSet<String>();
                    Set<String> apps = new HashSet<String>();
                    Set<String> funcs = new HashSet<String>();
                    for (Entity vm : result.getResult()) {
                        vms.add(vm.getName());
                        if (vm.contains(StateConstants.APPSERVICE)) {
                            apps.add(vm.get(StateConstants.APPSERVICE));
                        }
                    }

                    if (vms.size() > 0) {
                        affects.append(" VMs: ").append(StringUtils.join(vms, ' '));
                    }
                    if (apps.size() > 0) {
                        affects.append(" App[").append(StringUtils.join(apps, ' ')).append(']');
                    }
                    if (funcs.size() > 0) {
                        affects.append(" Func[").append(StringUtils.join(funcs, ' ')).append(']');
                    }
                }
            } else if (IndexManager.SERVER.equals(e.getType()) &&
                StateConstants.COMPUTETYPE_OPENSTRATUS.equalsIgnoreCase(e.get(StateConstants.COMPUTETYPE))) {
                EntityResult result = IndexManager.getInstance().search(IndexManager.getInstance().getMaster(), 
                    IndexManager.KVM, StateConstants.ASSETID, 
                    e.get(StateConstants.ASSETID), 20);
                if (result != null && result.getResult() != null) {
                    Set<String> tenants = new HashSet<String>();
                    for (Entity vm : result.getResult()) {
                        if (vm.contains(StateConstants.USERNAME)) {
                            tenants.add(vm.get(StateConstants.USERNAME));
                        }
                    }

                    if (tenants.size() > 0) {
                        affects.append(" Tenants[").append(StringUtils.join(tenants, ' ')).append(']');
                    }
                }
            } else if ((IndexManager.SERVER.equals(e.getType()) ||
                IndexManager.VM.equals(e.getType())) &&
                "true".equals(e.get(StateConstants.HAS_APP))) {
                if (e.contains(StateConstants.APPSERVICE)) {
                    affects.append(" App[").append(e.get(StateConstants.APPSERVICE)).append(']');
                }
            } else if (IndexManager.VM.equals(e.getType())) {
                affects.append(" no-app");
            }
        }
        return affects.toString();
    }

    public static String affectsInstance(Entity e, String id, boolean isroot) {
        StringBuilder affects = new StringBuilder();
        if (e != null) {
            if (isroot) {
                affects.append(" ").append(e.get(StateConstants.CLASS_OF_SERVICE));
            }
            if (e.contains(StateConstants.HOSTNAME) &&
                (id == null || !id.equals(e.get(StateConstants.HOSTNAME)))) {
                affects.append(" ").append(e.get(StateConstants.HOSTNAME));
            }
            if (e.contains(StateConstants.APPSERVICE)) {
                affects.append(" App[").append(e.get(StateConstants.APPSERVICE)).append(']');
            }
        }
        return affects.toString();
    }
    
    public static Entity buildJobDetailFromMessage(Entity messageEntity) {
		
    	String message = messageEntity.get("message");	
	    JobStatusEnum status = null;
	    String jobName = "";
	    String userName = "";
	    String failureReason = "";
	    String target = "";
	    String fqdn = "";
	    String reservedResource = "";
		try {
			if (message.matches(".*succeeded.*")) {

				Matcher j = JOB_REGEX.matcher(message);
				if (j.find()) {
					jobName = j.group();
				}

				Matcher u = USER_REGEX.matcher(message);
				if (u.find()) {
					userName = u.group(1);
				}

				status = JobStatusEnum.COMPLETED;

			} else if (message.matches(".*failed REASON:.*[A-Z]*")) {

				Matcher j = JOB_REGEX.matcher(message);
				if (j.find()) {
					jobName = j.group();
				}

				Matcher u = USER_REGEX.matcher(message);
				if (u.find()) {
					userName = u.group(1);
				}

				Matcher r = REASON_REGEX.matcher(message);
				if (r.find()) {
					failureReason = r.group(1);
					if (!StringUtils.isBlank(failureReason)) {
						if (failureReason.startsWith("[")) {
							failureReason = failureReason.substring(1);
						}
						if (failureReason.endsWith("]")) {
							failureReason = failureReason.substring(0,
									failureReason.length() - 1);
						}
					}
				}

				status = JobStatusEnum.ERROR;

			}

			if (message.indexOf("ASSET") >= 0) {
				Matcher matcher = ASSET_REGEX.matcher(message);
				if (matcher.find()) {
					target = matcher.group();
				}
			} else {
				Matcher matcher = RACK_REGEX.matcher(message);
				if (matcher.find()) {
					target = matcher.group();
				}
			}

			// retrieve fqdn from message
			Matcher matcher = FQDN_REGEX.matcher(message);
			while (matcher.find()) {
				fqdn = matcher.group();
			}

			// retrieve reserved resource from message
			matcher = RR_REGEX.matcher(message);
			while (matcher.find()) {
				reservedResource = matcher.group();
			}

			if (StringUtils.isBlank(jobName) || 
				StringUtils.isBlank(userName)|| 
				StringUtils.isBlank(target)) {
				return null;
			}

			Entity details = new Entity(Entity.DIAGNOSTICS_SERVICE, "message",
					jobName);
			details.set("jobName", jobName);
			details.set("jobOwner", userName);
			details.set("executionStatus", status.toString());
			details.set("target", target);
			details.set("fqdn", fqdn);
			details.set("reservedResource", reservedResource);
			if (status == JobStatusEnum.ERROR
					&& !StringUtils.isBlank(failureReason)
					&& !"null".equals(failureReason)) {
				details.set("reason", failureReason);
			}

			details.set("date", messageEntity.get("date"));
			return details;
		} catch (Exception e) {
			LOG.DEBUG(MessagingUtil.class, "Malformed message: " + e.getMessage());
		}
        return null;
	}
    
	public static Entity buildTicketDetailFromMessage(Entity messageEntity) {

		String message = messageEntity.get("message");
		String manufacturer = "";
		String userName = "";
		String faultList = "";
		try {
			Matcher r = FAULT_REGEX.matcher(message);
			if (r.find()) {
				faultList = r.group(1);
				if (StringUtils.isNotBlank(faultList)) {
					if (faultList.startsWith("[")) {
						faultList = faultList.substring(1);
					}
					if (faultList.endsWith("] ")) {
						faultList = faultList.substring(0,
								faultList.length() - 2);
					}
				}
			}

			Matcher u = USER_REGEX.matcher(message);
			if (u.find()) {
				userName = u.group(1);
			}

			Matcher j = MANUFACTURER_REGEX.matcher(message);
			if (j.find()) {
				manufacturer = j.group(1);
			}
			
			if (StringUtils.isBlank(manufacturer)
					|| StringUtils.isBlank(userName)
					|| StringUtils.isBlank(faultList)) {
				return null;
			}

			Entity details = new Entity(Entity.DIAGNOSTICS_SERVICE, "message",
					manufacturer);
			details.set("manufacturer", manufacturer);
			details.set("ticketOwner", userName);
			if (StringUtils.isNotBlank(faultList)) {
				details.set("faults", faultList);
			}

			details.set("date", messageEntity.contains("date") ? messageEntity.get("date") : "");
			return details;
		} catch (Exception e) {
			LOG.DEBUG(MessagingUtil.class, "Malformed message: " + e.getMessage());
		}
        return null;
	}
	
	public static Entity buildRackDetailFromMessage(Entity messageEntity) {

		String message = messageEntity.get("message");
		JobStatusEnum status = null;
		String manufacturer = "";
		String userName = "";
		String faultList = "";
		try {

			Matcher u = USER_REGEX.matcher(message);
			if (u.find()) {
				userName = u.group(1);
			}

			Matcher m = RACKMFG_REGEX.matcher(message);
			if (m.find()) {
				manufacturer = m.group(1);
			}

			if (StringUtils.isBlank(manufacturer)
			|| StringUtils.isBlank(userName)) {
				return null;
			}

			if (message.matches(".*succeeded.*")) {

				Matcher f = RACKVALIDSUCCESS_REGEX.matcher(message);
				if (f.find()) {
					faultList = f.group(1);
					if (StringUtils.isNotBlank(faultList)) {
						faultList = faultList.substring(0, faultList.indexOf("FAULTY") -2);
					}
				}
				status = JobStatusEnum.COMPLETED;

			} else if (message.matches(".*failed.*")) {

				Matcher f = RACKVALIDFAIL_REGEX.matcher(message);
				if (f.find()) {
					faultList = f.group(1);
					if (StringUtils.isNotBlank(faultList)) {
						faultList = faultList.substring(0, faultList.indexOf("FAULTY") -2);
					}
				}
				status = JobStatusEnum.ERROR;

			}

			Entity details = new Entity(Entity.DIAGNOSTICS_SERVICE, "message",
					manufacturer);
			details.set("manufacturer", manufacturer);
			details.set("jobOwner", userName);
			details.set("executionStatus", status.toString());
			if (StringUtils.isNotBlank(faultList)) {
				details.set("faults", faultList);
			}

			details.set("date", messageEntity.contains("date") ? messageEntity.get("date") : "");
			return details;
		} catch (Exception e) {
			LOG.DEBUG(MessagingUtil.class, "Malformed message: " + e.getMessage());
		}
        return null;
	}

	public static Entity buildOutageDetailFromMessage(Entity messageEntity) {

		String message = messageEntity.get("message");
		try {
		    String viewid = null;
		    String view = null;
            Matcher v = VIEW_REGEX.matcher(message);
            if (v.find()) {
                viewid = v.group(1);
                view = v.group(2);
            }

            if (StringUtils.isBlank(viewid) || StringUtils.isBlank(view)) {
                return null;
            }

		    String status;
			if (message.indexOf("Lumos:Outage") > 0) {
				status = "Outage";
			} else if (message.indexOf("Lumos:Alert") > 0) {
				status = "Alert";
			} else if (message.indexOf("Lumos:Dependency-Alert") > 0) {
				status = "Dependency-Alert";
			} else if (message.indexOf("Lumos:Warning") > 0) {
				status = "Warning";
			} else if (message.indexOf("Lumos:Healthy") > 0) {
				status = "Healthy";
			} else {
                return null;
            }
			
			Entity details = new Entity(Entity.DIAGNOSTICS_SERVICE, "message", view);
			details.set("id", viewid);
			details.set("status", status);
			details.set("date", messageEntity.contains("date") ? messageEntity.get("date") : "");
			return details;
		} catch (Exception e) {
			LOG.DEBUG(MessagingUtil.class, "Malformed message: " + e.getMessage());
		}

        return null;
	}
}
