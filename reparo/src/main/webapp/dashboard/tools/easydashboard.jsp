<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="tools" />
</jsp:include>
<style type="text/css">

.content{
  height: 100px;
    
}
<%
	EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
    String message = "";
    if(null != it){
    	message = it.getStatus().getMessage();
    }
	
  
%>
</style>
This tool has been removed.
<!-- 
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Easy DashBoard Building
		</div>
		<div>
		   <form id="easy_dashboard" method="POST">
		      <div class="box-table">
		        <div class="content-inner">
		           <table class="table table-condensed">
		              <tr><td><b>API:</b></td> <td> <input id="source_url" type="text" class="input-large" name="source_url" value=""
                data-placement="right" placeholder="API to load data"></td></tr>
                      <tr><td><b>Headers:</b></td> <td> <input id="headers" type="text" class="input-large" name="headers" value=""
                data-placement="right" placeholder="header for the API"></td></tr>
                	  <tr><td><b>Method:</b></td> <td> <input id="method" type="text" class="input-large" name="method" value=""
                data-placement="right" placeholder="method(post/get) for the API"></td></tr>
                	  <tr><td><b>Body:</b></td> <td> <input id="body" type="text" class="input-large" name="body" value=""
                data-placement="right" placeholder="body for the API"></td></tr>
                	  <tr><td><b>ES:</b></td> <td> <input id="dest_url" type="text" class="input-large" name="dest_url" value=""
                data-placement="right" placeholder="c3-metrics.vip.ebay.com:9200"></td></tr>
                	  <tr><td><b>IndexName:</b></td> <td> <input id="index_name" type="text" class="input-large" name="index_name" value=""
                data-placement="right" placeholder="index name"></td></tr>
                	  <tr><td><b>Cron:</b></td> <td> <input id="cron" type="text" class="input-large" name="cron" value=""
                data-placement="right" placeholder="cron express,e.g * */2 * * * "></td></tr>
                 	  <tr><td><b>JsonPath:</b></td> <td> <input id="jsonpath" type="text" class="input-large" name="jsonpath" value=""
                data-placement="right" placeholder="$.result.result[*]"></td></tr>
                      <tr style="display: none"><td><b>op:</b></td> <td> <input id="op" type="text" class="input-large" name="op" value=""></td></tr>
		           </table>
		        </div>
		        <div class="box-footer">
		            <a href="#" class="btn btn-primary" onClick="RegDashboard()">RegDashboard</a> &nbsp;&nbsp;
		            <a href="#" class="btn btn-primary" onClick="UnRegDashboard()">UnRegDashboard</a>
		            
		        </div>
		        
		      </div>
		   </form>
		   <div>
		 <% if(StringUtils.isNotBlank(message)) {%>
		   		<b><%=message%></b>
		   <%} %>
		   </div>
		</div>
	</div>
</div>
-->
<script type="text/javascript">
	function RegDashboard(){
		var url ="/reparo/v2/tools/easydashboard";
		$("#op").val('add')
		$("#easy_dashboard").attr("action", url);
	    $("#easy_dashboard").attr("type", "POST");
	    $("#easy_dashboard").submit();
	    $("#op").val('')
	}
	
	function UnRegDashboard(){
		var url ="/reparo/v2/tools/easydashboard";
		$("#op").val('del')
		$("#easy_dashboard").attr("action", url);
	    $("#easy_dashboard").attr("type", "POST");
	    $("#easy_dashboard").submit();
	    $("#op").val('')
	}
</script>
<%@include file="../../apifooter.jsp"%>
