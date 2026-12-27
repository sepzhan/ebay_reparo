package com.ebay.cloud.reparo.workflow.tasks;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.springframework.http.*;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.util.HashMap;
import java.util.Map;

@Deprecated
@TaskDescription(description = "Index data to elastic search cluster", mockable = true, outputExample = "{status:success}")
public class DataFetchAndIndexTask extends BaseTask {

    @TaskInput(alias = "dataloader", description = "dataloader name defined in reparo-indexer, defaultDataLoader by default.")
    private String dataLoader;
    @TaskInput(alias = "dataparser", description = "dataparser name defined in reparo-indexer, defaultDataParser by default.")
    private String dataParser;
    @TaskInput(alias = "dataloaderconfig", description = "json format configuration to configure the dataloader.")
    private String dataLoaderConfig;

    private JSONObject dataLoaderConfigJson;

    @TaskInput(alias = "datasourceurl", description = "url for getting data to ")
    private String dataSourceUrl;
    @TaskInput(alias = "headers", description = "headers for calling data source url, seperated by colon if there are multiple headers")
    private String headers;
    @TaskInput(alias = "method", description = "http method supported by the datasource url, GET by default")
    private String method;
    @TaskInput(alias = "body", description = "Body to put in http request")
    private String body;

    @TaskInput(alias = "elasticsearchendpoint", description = "Endpoint of ElasticSearch cluster, by default is es5c3metrics-slc07-write-vip-zv696.vip.stratus.slc.ebay.com")
    private String elasticSearchEndpoint;
    @TaskInput(required = true,alias = "indexname", description = "The index name.")
    private String indexName;
    @TaskInput(alias = "indexnamingpattern", description = "The naming pattern for index name, daily, weekly or original.")
    private String indexNamingPattern;
    @TaskInput(defaultValue = "reparo_data", description = "The doc type.")
    private String docType;

    private boolean useDefaultDataLoader=false;

    @Override
    public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception {
        String indexerUrl = PaasContext.getProperty("dataFetchAndIndexer.uri");
        JSONObject jsonInput = new JSONObject();
        jsonInput.put("dataLoader", dataLoader);
        jsonInput.put("dataParser", dataParser);
        jsonInput.put("dataLoaderConfig", dataLoaderConfigJson);
        jsonInput.put("es_endpoint", elasticSearchEndpoint);
        jsonInput.put("indexName", indexName);
        jsonInput.put("indexNamingPattern", indexPattern.getIndexPattern(indexNamingPattern).getValue());
        jsonInput.put("docType", docType);

        RestTemplateService restTemplateService = new RestTemplateService();
        HttpHeaders headers = new HttpHeaders();
        headers.add("Content-Type","application/json");
        HttpEntity<String> stringEntity = new HttpEntity<String>(jsonInput.toString(),headers);
        String output = "";
        try {
            ResponseEntity<String> response = restTemplateService.exchange(indexerUrl, HttpMethod.POST, stringEntity, String.class);
            if (response.getStatusCode() == HttpStatus.OK) {
                output = response.getBody();
            }
        } catch (Exception ex) {
            if (ex instanceof RestClientException) {
                // if get business error when calling api
                if (ex instanceof ResourceAccessException) {
                    output = ex.getMessage();
                } else if (ex instanceof HttpStatusCodeException) {
                    // Exception thrown when an HTTP 4xx or 5xx is received.
                    HttpStatusCodeException hsce = (HttpStatusCodeException) ex;
                    Map<String, Object> respMap = new HashMap<>();
                    respMap.put("headers", hsce.getResponseHeaders());
                    respMap.put("statusCode", hsce.getStatusCode());
                    String body = hsce.getResponseBodyAsString();
                    JsonNode bodyJson = JacksonUtil.readValue(body, JsonNode.class);
                    if (bodyJson != null) {
                        respMap.put("body", bodyJson);
                    } else {
                        respMap.put("body", body);
                    }
                    output = JacksonUtil.toJSon(respMap);
                } else {
                    output = ex.getMessage();
                }
            }
        }
        return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, output);
    }

    @Override
    public boolean validateInput(TaskContext taskContext) throws Exception {
        dataLoader = taskContext.getTaskStringFormProperty("dataloader");
        if(StringUtils.isBlank(dataLoader)){
            dataLoader = PaasContext.getProperty("dataFetchAndIndexer.default.loader");
        }
        dataLoaderConfig = taskContext.getTaskStringFormProperty("dataloaderconfig");
        if(StringUtils.isNotBlank(dataLoaderConfig)){
            dataLoaderConfigJson = JacksonUtil.readValue(dataLoaderConfig,JSONObject.class);
        }
        if(StringUtils.equalsIgnoreCase(dataLoader, PaasContext.getProperty("dataFetchAndIndexer.default.loader"))){
            useDefaultDataLoader=true;
        }
        dataParser = taskContext.getTaskStringFormProperty("dataparser");
        if(StringUtils.isBlank(dataParser)){
            dataParser = PaasContext.getProperty("dataFetchAndIndexer.default.parser");
        }

        dataSourceUrl = taskContext.getTaskStringFormProperty("datasourceurl");
        headers = taskContext.getTaskStringFormProperty("headers");
        method = taskContext.getTaskStringFormProperty("method");
        if(StringUtils.isBlank(method)){
            method="GET";
        }
        body = taskContext.getTaskStringFormProperty("body");

        if(useDefaultDataLoader){
            if(StringUtils.isBlank(dataSourceUrl)&&dataLoaderConfigJson==null){
                ((TaskContextImpl)taskContext).setErrorMessage("DataSourceUrl or dataLoaderConfig must be specified if using default data loader.");
                return false;
            }else{
                if(dataLoaderConfigJson==null){
                    dataLoaderConfigJson = new JSONObject();
                    dataLoaderConfigJson.put("endpoint",dataSourceUrl);
                    String[] headerArray = headers.split(";");
                    if(headerArray.length>0){
                        JSONObject jsonHeaders = new JSONObject();
                        for(int i=0;i<headerArray.length;i++){
                            String[] headerEntry = headerArray[i].split(":");
                            String key = headerEntry[0];
                            String value = headerEntry.length==2?headerEntry[1]:"";
                            jsonHeaders.put(key,value);
                        }
                        dataLoaderConfigJson.put("headers",jsonHeaders);
                    }
                    dataLoaderConfigJson.put("method",method);
                    if(StringUtils.equalsIgnoreCase(method,"post")){
                        dataLoaderConfigJson.put("body", body);
                    }
                }
            }
        }

        elasticSearchEndpoint = taskContext.getTaskStringFormProperty("elasticsearchendpoint");
        indexName = taskContext.getTaskStringFormProperty("indexname");
        indexNamingPattern = taskContext.getTaskStringFormProperty("indexnamingpattern");
        docType = taskContext.getTaskStringFormProperty("doctype");
        if(StringUtils.isBlank(indexName)){
            ((TaskContextImpl)taskContext).setErrorMessage("Index name is empty");
            return false;
        }

        return true;
    }

    public enum indexPattern{
        ORIGINAL("original"),
        DAILY ("daily"),
        MONTHLY ("monthly"),

        ;
        private String value;

        indexPattern(String value){
            this.value=value;
        }

        public String getValue() {
            return value;
        }

        public static indexPattern getIndexPattern(String indexPatternStr){
            for(indexPattern item : indexPattern.values()){
                if(StringUtils.equalsIgnoreCase(indexPatternStr,item.getValue())){
                    return item;
                }
            }
            return indexPattern.DAILY;
        }
    }
}
