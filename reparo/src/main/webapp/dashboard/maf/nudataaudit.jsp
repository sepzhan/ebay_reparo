<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="nudataaudit" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>

<span style="float:right">
<a href="/dashboard/maf/index.jsp">MAF</a><br/>
</span>

<%
if (result == null) {
%>
    <b>Did not find any nudata assets in marked down state.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    %>
    
    <% List<Entity> assets = result.getResult();
    if (assets.size() > 0) { %>  
    		<table class="table table-condensed table-nonfluid"><tbody><tr>
    			<td style="text-align:center"><b>Nudata Assets Marked Down</b><br/><div class="btn btn-success btn-small"><h4><%=metaData.get("all")%></h4></div></td>
    		</tr></tbody></table>
    		<br/>
    		
    		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
	    <thead>
	    <tr><th>Asset</th><th>Fqdn</th><th>Status</th><th>MAF Jobid</th><th>Job Owner</th>
	    </thead><tbody>
	    <% for (Entity easset : assets) { %>
	    	<tr>
				<td><%=easset.get("assetid")%></td>
				<td><%=easset.get("fqdn")%></td>
				<td><%=easset.get("status")%></td>
				<td><%=easset.get("jobid")%></td>
				<td><%=easset.get("owner")%></td>
			</tr>
	    <% } %>
    	 </tbody></table>
    	 <button id="markupbtn" class="btn btn-primary" onclick="if(confirm('Are you sure to markup all these nudata nodes?')){submitMarkup();}">Mark Up All</button>
    	 &nbsp;<br/>&nbsp;
	     <div class="markup-result-container hidden">
            <span style="float:right">
				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closeLog('markup-result-container')">&times;</button>
			</span>
            <div class="markup-result"></div>
         </div>
    <% } else {%>
    		<b>Did not find any nudata assets in marked down state.</b>
    <% } %>
    
    <script type="text/javascript">
		$("#table1").tablesorter({sortList: [[0,0]]});
	</script>

<% } %>
</div>
<script type="text/javascript"> 

	function closeLog(container_div) {
		try {
	    	$("."+container_div).addClass("hidden");
	        $("."+container_div).hide();	        
	    } catch(e) {
	    	console.log(e)
	    }
	}
	
	function syntaxJson(data) {
		try {
			var json = JSON.parse(data);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>"+json+"</pre>";
			}
		} catch (e) {
		}
		return "<pre>"+data+"</pre>";
	}
	
	function syntaxJsonString(data) {
		try {
			var json = data;
			if (typeof json != 'object') {
				json = JSON.parse(data);
			}
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return json;
			}
		} catch (e) {
		}
		return data;
	}
	
	function submitMarkup() {
		$.ajax({
		    type:"GET",
		    url :"/reparo/maf/triggermarkupall",
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){		    	
		    	$(".markup-result-container").removeClass('hidden');
		    	$(".markup-result-container").show();
		    	$(".markup-result").html('<pre><i class="icon-refresh" style="margin-right: 5px;"></i>Submitting ...</pre>');
		    },
		    success:function(data){
		    	//alert(JSON.stringify(data));
		    	console.log(data);
		    	$(".markup-result").html(syntaxJson(data.status.message));
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	;
		    },
		    error: function(){
		    	$(".markup-result").html(syntaxJson("Faild to submit mark up requests, please retry later."));
		    	//$(checkTrigger).show();
		    }
		 });
	}
</script>
<%@include file="../../apifooter.jsp"%>
