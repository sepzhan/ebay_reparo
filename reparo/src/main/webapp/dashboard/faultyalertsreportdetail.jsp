<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.heatmap.base.MetricConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.lcm.LifeCycleManager.AssetHealthStatus" %>
<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONArray" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Arrays" %>
<%@page import="java.util.Calendar" %>
<%@page import="com.ebay.cloud.reparo.heatmap.MetricType" %>
<%@include file="../header.jsp"%>
<style type="text/css">
  .box{
  line-height:25px;
  border:1px solid #e1e3e2;
  padding:5px;
  height:30px;
  text-align:center;
  max-width: 60px;
  min-width: 30px;
  border-radius:3px 3px 3px 3px;
  box-shadow: 3px 3px 2px 1px rgba(34, 25, 25, 0.5);
  display:inline-block;
  margin-left:5px;
  margin-bottom:10px;
  font-weight: bold;
}  

.healthy{
  color: #468847;
  background-color: #dff0d8;
  border-color: #dff0d8;
}
.disable{
  background-color:#A9A9A9;
  border-color:	#A9A9A9;
}
.warn{
   background-color:#DC143C;
   border-color:#DC143C;
}
    
</style>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="alertsreport" />
</jsp:include>

<%
String type = request.getParameter("type");
String subType = request.getParameter("subType");
String faultyTypes = request.getParameter("faultyTypes");
List<String> subTypeList = new ArrayList();
if(StringUtils.isNotBlank(subType)){
	subTypeList.addAll(Arrays.asList(subType.split(",")));
}
List<String> faultyTypeList = new ArrayList();
if(StringUtils.isNotBlank(faultyTypes)){
	faultyTypeList.addAll(Arrays.asList(faultyTypes.split(",")));
}

EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

Map<String,List<Entity>> domainMap = new HashMap<String,List<Entity>>();
Calendar calendar = Calendar.getInstance();
int days = PaasContext.getIntProperty("heatmap.report.intervals", 7);
calendar.add(Calendar.DAY_OF_MONTH, -days);
String start = DateUtil.formatSel(calendar.getTime());
if(null != result){
	for(Entity entity : result.getResult()){
		String rr = entity.get(StateConstants.RESERVED_RESOURCE);
		List<Entity> domainList = null;
		if(domainMap.containsKey(rr)){
			domainList = domainMap.get(rr);
		}else{
			domainList = new ArrayList<Entity>();
		}
		domainList.add(entity);
		domainMap.put(rr, domainList);
	}
}

String user = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
%>

<div class="resultdata">
    <h3>Alerted Assets Report From <%=start%></h3>
    <table border=0 cellpadding=2 cellspacing=2 style="border-collapse:separate; border-spacing:0px 15px;margin-bottom: 20px;">
      <tr>
        <td style="width: 100px;"><b>Alert Type</b>&nbsp;&nbsp;</td>
        <td>
           <select id="alert_type" name="alert_type" style="margin-top: 12px;"> 
              <%for(MetricType metricType : MetricType.values()) {
            	  String mType = metricType.getType();
              %>
               <option value="<%=mType%>" <% if(StringUtils.equalsIgnoreCase(mType, type)) {%>selected='selected'<%} %>><%=mType%></option>
              <%} %>
              <option value="all" <%if(StringUtils.equalsIgnoreCase(type, "all") || StringUtils.isBlank(type)) {%> selected='selected'<%} %>>all</option>
           </select>
           &nbsp;&nbsp;<input type="button" class="btn btn-small" value="Search" onclick="search()">
        </td>
      </tr>
      <%for(MetricType metricType : MetricType.values()) {
    	   String mType = metricType.getType(); %>
          <tr id="<%=mType%>_items" style="display: none;">
             <td style="width: 100px;"><b>Alert Items &nbsp;&nbsp;</b></td>
             <td>
                <%for(String item : metricType.getItems()) {
                	%>
                   <input type="checkbox" name= "<%=mType%>_name_items" value="<%=item%>" <%if(subTypeList.isEmpty() || subTypeList.contains(item)) {%> checked="checked" <%} %> onclick="check(this)"/><%=item%> &nbsp;
                <%} %>
                <%if(StringUtils.equalsIgnoreCase(mType, "sensor")) {%>
                  <input type="checkbox" name= "<%=mType%>_name_items" value="CHASSIS" <%if(subTypeList.isEmpty() || subTypeList.contains("CHASSIS")) {%> checked="checked" <%} %> onclick="check(this)"/>CHASSIS &nbsp;
                <%} %>
                
             </td>
          
          </tr>
          <tr id="<%=mType%>_faulty" style="display: none;">
             <td style="width: 100px;"><b>Faulty Types &nbsp;&nbsp;</b></td>
             <td>
               <%for(String ftype : metricType.getFaultyTypes()) {
            	   
            	   %>
            	   <% if(metricType.getFaultyTypes().size() == 1) { %>
            	      <input type="checkbox" name= "<%=mType%>_name_faulty" value="<%=ftype%>" checked="checked" disabled="disabled"/><%=ftype%> &nbsp;
            	   <%} else {%>
            	       <input type="checkbox" name= "<%=mType%>_name_faulty" value="<%=ftype%>" <%if(faultyTypeList.isEmpty() || faultyTypeList.contains(ftype)) { %>checked="checked" <%} %>  /><%=ftype%> &nbsp;
            	   <%} %>
                  
               <%} %>
             </td>
          </tr>
          <tr id="<%=mType%>_notes" style="display: none;">
              <td style="width: 100px;" ><b>Notes</b>&nbsp;&nbsp;</td>
              <td style="font-size: 0.8em"><%=metricType.getInfo()%></td>
          </tr>
      <%} %>
    
    </table>
    <% for(Map.Entry<String,List<Entity>> entry : domainMap.entrySet()) {
	   String domain = entry.getKey();
	   List<Entity> domainList = entry.getValue();
	   EntityResult domainResult = new EntityResult(domainList);
	   
   %>
     <div><h3 style="display: inline-block;"><%=domain%> &nbsp;&nbsp;</h3>  
     <div class="btn btn-danger btn-large" style="margin-bottom: 15px;"><%=domainList.size()%></div>
     <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")){ %>
       <div class="btn btn-large" style="margin-bottom: 15px;"><%=datacenter%>&nbsp;<%=domainResult.countEntitiesLike(StateConstants.DATACENTER, datacenter)%></div>
     <%} %>
     
     </div>
    
     <table class="table table-condensed" style="margin-bottom: 20px;">
         <% for(Entity entity : domainList) { %>
           <tr>
              <td><a href = "/reparo/v2/heatmap/metricsdetail/<%=entity.getName()%>"><%=entity.getName()%></a></td>
              <td><%=entity.get(MetricConstants.FAULTY_ITEMS)%></td>
              <td><%=entity.get(StateConstants.SKU) %></td>
              <td><%=entity.get(StateConstants.MANUFACTURER)%></td>
           </tr>
         <%} %>
     </table>

   <%} %>
   <%if(AuthManager.getInstance().isAdmin(user)) {%>
      <input type="button" class="btn btn-small" value="Send Report" onclick="sendReport()" id = "send">
      <input type="button" class="btn btn-small" value="report sent sucessfully" style="display:none; " id = "sent">
   <%} %>
<br/><br/>
</div>

<%@include file="../apifooter.jsp"%>
<script type="text/javascript">
     $(function(){
    	 $("#alert_type").change(function(){
    		 var selectedType = $(this).val();
    		 $("#alert_type option").each(function(){
    			 var type = $(this).val().trim();
    			 if(selectedType.trim() == type){
    				 $("#"+type+"_items").show();
    				 $("#"+type+"_faulty").show();
    				 $("#"+type+"_notes").show();
    				 var itemInputName = selectedType+"_name_items";
    				 $("input[name="+itemInputName+"]").each(function(){
    					 $(this).attr("checked","checked");
    				 });
    				 var faultyInputName = selectedType+"_name_faulty";
    				 $("input[name="+faultyInputName+"]").each(function(){
    					 $(this).attr("checked","checked");
    				 });
    		      }
    			 else{
    				 $("#"+type+"_items").hide();
    				 $("#"+type+"_faulty").hide();
    				 $("#"+type+"_notes").hide();
    			 }
    			 
    		 });
    	 });
    	 
    	 var selectType = $("#alert_type").val().trim();
    	 $("#"+selectType+"_items").show();
    	 $("#"+selectType+"_faulty").show();
    	 $("#"+selectType+"_notes").show();
    	 
    	 
     });
     
     function search(){
    	 var selectType = $("#alert_type").val().trim();
    	 var inputName = selectType+"_name_items"
    	 var selectItems = '';
    	 $("input[name="+inputName+"]:checked").each(function(index){
    		 selectItems+=$(this).val()+","
    	 });
    	 selectItems=selectItems.substring(0,selectItems.length - 1);
    	 var selectFaulty = '';
    	 var inputFaultyName = selectType.trim()+"_name_faulty";
    	 $("input[name="+inputFaultyName+"]:checked").each(function(index){
    		 selectFaulty+=$(this).val()+","
    	 });
    	 selectFaulty=selectFaulty.substring(0,selectFaulty.length - 1);
    	 window.location.href = '/reparo/v2/heatmap/report?type='+selectType+"&subType="+selectItems+"&faultyTypes="+selectFaulty
     }
     
     function check(Obj){
    	 $(this).attr("checked")
     }
     function sendReport(){
    	 var selectType = $("#alert_type").val().trim();
    	 var inputName = selectType+"_name_items"
    	 var selectItems = '';
    	 $("input[name="+inputName+"]:checked").each(function(index){
    		 selectItems+=$(this).val()+","
    	 });
    	 selectItems=selectItems.substring(0,selectItems.length - 1);
    	 var selectFaulty = '';
    	 var inputFaultyName = selectType.trim()+"_name_faulty";
    	 $("input[name="+inputFaultyName+"]:checked").each(function(index){
    		 selectFaulty+=$(this).val()+","
    	 });
    	 selectFaulty=selectFaulty.substring(0,selectFaulty.length - 1);
    	 $.ajax({
    		url : '/reparo/v2/heatmap/sendreport?type='+selectType+"&subType="+selectItems+"&faultyTypes="+selectFaulty,
 			type : 'POST',
 			dataType : 'JSON',
 			cache : false,
 			success:function(data){
 				var status = data.status;
 				if(status.status == 'OK'){
 					$("#send").hide();
 					$("#sent").show();
 				}
 			},
 			error:function(err){
 				
 			}
    	 });
     }
     
     function showClickButton(Obj){
    	 $(Obj).next().show();
     }
     
</script>


