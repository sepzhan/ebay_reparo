//package com.ebay.cloud.reparo.api.v2;
//
//import java.text.DateFormat;
//import java.text.SimpleDateFormat;
//import java.util.ArrayList;
//import java.util.Date;
//import java.util.HashMap;
//import java.util.LinkedList;
//import java.util.List;
//import java.util.Map;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.ws.rs.GET;
//import javax.ws.rs.Path;
//import javax.ws.rs.Produces;
//import javax.ws.rs.QueryParam;
//import javax.ws.rs.core.Context;
//import javax.ws.rs.core.HttpHeaders;
//import javax.ws.rs.core.Response;
//import javax.ws.rs.core.UriInfo;
//
//import org.apache.commons.lang3.StringUtils;
//import org.jsoup.helper.StringUtil;
//
//import com.ebay.cloud.reparo.api.data.Entity;
//import com.ebay.cloud.reparo.api.data.EntityResponse;
//import com.ebay.cloud.reparo.api.data.EntityResult;
//import com.ebay.cloud.reparo.api.data.PaasStatus;
//import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
//import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
//import com.ebay.cloud.reparo.db.mongo.data.MongoReparoSPCStatusDao;
//import com.ebay.cloud.reparo.db.mongo.data.MongoReparoWarmCacheAuditDao;
//import com.ebay.cloud.reparo.db.mongo.data.ReparoSPCStatus;
//import com.ebay.cloud.reparo.db.mongo.data.ReparoWarmCacheAudit;
//import com.ebay.cloud.reparo.scheduler.JobId;
//import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
//import com.ebay.cloud.reparo.db.mongo.data.MongoReparoWarmCacheAuditDao.IStoreCallback;
//import com.ebay.cloud.reparo.util.LOG;
//import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
//
//import net.sf.json.JSONObject;
//
//@Path("/v2/mongo/data")
//public class MongoDbData {
//    @GET
//    @Path("spc")
//    @Produces("application/json")
//    public Response pullSPCStatus(@QueryParam("startDate") final String startDate, @QueryParam("endDate") final String endDate, @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
//        String output = "json";
//
//        final EntityResponse r = new EntityResponse("spcStatus", null, uriInfo, headers, request);
//        List<Entity> entities = new ArrayList<>();
//
//        Date dstart, dend;
//        String startDateConvert = startDate;
//        String endDateConvert = endDate;
//        DateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSZ");
//        try {
//            if(StringUtils.isBlank(startDateConvert)) {
//                dstart = new Date();
//            } else {
//                if (startDateConvert.length() == "yyyy-MM-dd HH:mm:ss".length()) {
//                    fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
//                } else {
//                    StringBuilder dateBuilder = new StringBuilder(startDateConvert);
//                    Character character = dateBuilder.charAt(startDateConvert.length() - 5);
//                    if (character.equals(' ')) {
//                        dateBuilder.setCharAt(startDateConvert.length() - 5, '+');
//                        startDateConvert = dateBuilder.toString();
//                    }
//                }
//                dstart = fmt.parse(startDateConvert);
//
//            }
//
//            fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSZ");
//            if(StringUtils.isBlank(endDateConvert)) {
//                dend = new Date();
//            } else {
//                if (endDateConvert.length() == "yyyy-MM-dd HH:mm:ss".length()) {
//                    fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
//                } else {
//                    StringBuilder dateBuilder = new StringBuilder(endDateConvert);
//                    Character character = dateBuilder.charAt(endDateConvert.length() - 5);
//                    if (character.equals(' ')) {
//                        dateBuilder.setCharAt(endDateConvert.length() - 5, '+');
//                        endDateConvert = dateBuilder.toString();
//                    }
//                }
//
//                dend = fmt.parse(endDateConvert);
//            }
//
//            List<ReparoSPCStatus> records = MongoReparoSPCStatusDao.getInstance().searchByDate(dstart, dend);
//            if(records != null && !records.isEmpty()) {
//                for(ReparoSPCStatus spc : records) {
//                    Entity entity = new Entity("spcstatus", "spc", spc.getId());
//                    entity.set("requesttime", Long.toString(spc.getRequestDate().getTime()));
//                    entity.set("az", spc.getAz());
//                    entity.set("item", spc.getItem());
//                    entity.set("message", spc.getMessage());
//                    entity.set("code", spc.getErrorCode());
//                    entity.set("success", Boolean.toString(spc.isSuccess()));
//                    entity.set("url", spc.getUrl());
//
//                    entities.add(entity);
//                }
//            }
//
//            EntityResult result = new EntityResult();
//            result.setResult(entities);
//            r.setResult(result);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch(Exception e) {
//            LOG.ERROR(this, "Error happens during parse " + startDate + " " + endDate + " " + e.getMessage());
//            r.getStatus().setStatusCode(PaasStatus.ERROR);
//            r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//        }
//
//        return r.finish(output, null, null);
//    }
//
//    @GET
//    @Path("warmcache")
//    @Produces("application/json")
//    public Response pullWarmCacheAudit(@QueryParam("hours") final String hours, @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
//        String output = "json";
//
//        final EntityResponse r = new EntityResponse("pullWarmCacheAudit", null, uriInfo, headers, request);
//        List<Entity> entities = new ArrayList<>();
//        try {
//            int ago = 48;
//            try {
//                ago = Integer.parseInt(hours);
//            } catch(Exception e) {
//                LOG.ERROR(this, e, "Error happens during parse hours " + hours);
//            }
//
//            MongoReparoWarmCacheAuditDao dao = MongoReparoWarmCacheAuditDao.getInstance();
//            final List<String> finalStatus = new LinkedList<>();
//            finalStatus.add(JobStatusEnum.COMPLETED.toString());
//            finalStatus.add(JobStatusEnum.ERROR.toString());
//            finalStatus.add(JobStatusEnum.CANCELLED.toString());
//            finalStatus.add(JobStatusEnum.UNKNOWN.toString());
//            finalStatus.add(JobStatusEnum.WARNING.toString());
//
//            dao.updateEmptyResult(new IStoreCallback() {
//
//                @Override
//                public Map<String, String> process(List<ReparoWarmCacheAudit> list) {
//                    Map<String, String> map = new HashMap<>();
//                    if(list == null || list.isEmpty()) {
//                        return map;
//                    }
//                    List<String> jobids = new LinkedList<>();
//                    for(ReparoWarmCacheAudit entry : list) {
//                        if(StringUtils.isBlank(entry.getJobid())) {
//                            continue;
//                        } else if(JobId.isValidJobId(entry.getJobid())) {
//                            jobids.add(entry.getJobid());
//                            LOG.INFO(this, "Search for jobid " + entry.getJobid());
//                        } else {
//                            LOG.INFO(this, "Invalid job id " + entry.getJobid());
//                            map.put(entry.getJobid(), "Trigger Failed");
//                        }
//                    }
//
//                    List<BaseJobDo> jobs = MongoBaseJobDAO.getInstance().findJobs(jobids);
//                    LOG.INFO(this, "Find job result " + jobs.size());
//                    if(jobs != null && !jobs.isEmpty()) {
//                        for(BaseJobDo job : jobs) {
//                            if(!StringUtils.isBlank(job.getJobStatus()) && finalStatus.contains(job.getJobStatus())){
//                                map.put(job.getJobId(), job.getJobStatus());
//                                LOG.INFO(this, "Search job status result " + job.getJobId() + " " + job.getJobStatus());
//                            } else {
//                                LOG.INFO(this, "Search job status result not final " + job.getJobId() + " " + job.getJobStatus());
//                            }
//                        }
//                    }
//
//                    return map;
//                }
//
//            });
//            List<ReparoWarmCacheAudit> list = dao.searchByDateByHoursago(new Date(), ago);
//            if(list != null && !list.isEmpty()) {
//                for(ReparoWarmCacheAudit entry : list) {
//                    Entity entity = new Entity("warmcacheaudit", "asset", entry.getAssetid());
//                    entity.set("assetid", entry.getAssetid());
//                    entity.set("jobid", entry.getJobid());
//                    entity.set("result", entry.getResult());
//                    SimpleDateFormat dt1 = new SimpleDateFormat("yyyy-MM-dd");
//                    entity.set("date", dt1.format(entry.getAuditDate()));
//                    entity.set("id", entry.getId());
//
//                    entities.add(entity);
//                }
//            }
//
//            EntityResult result = new EntityResult();
//            result.setResult(entities);
//            r.setResult(result);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        }catch(Exception e) {
//            LOG.ERROR(this, e, "Error happens during fetch data");
//            r.getStatus().setStatusCode(PaasStatus.ERROR);
//            r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//        }
//
//        return r.finish(output, null, null);
//
//    }
//}
