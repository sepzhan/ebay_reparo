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
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

Map<String,List<Entity>> domainMap = new HashMap<String,List<Entity>>();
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
String user = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
%>

<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="faultyAlertsReport" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062657,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
   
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

     function sendReport(){
    	 $.ajax({
    		url : '/reparo/v2/heatmap/sendreport',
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


