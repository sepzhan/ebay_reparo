<%@page import="com.ebay.cloud.reparo.spc.SPCApi"%>
<%@page import="org.apache.commons.collections.map.MultiValueMap"%>
<%@page import="java.util.Iterator"%>
<%@page import="com.ebay.cloud.reparo.timer.RollingCounter"%>
<%@page import="com.ebay.cloud.reparo.timer.*"%>
<%@page import="java.util.Set" %>
<%@page import="java.util.Arrays" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.Iterator" %>
<%@page import="com.ebay.cloud.reparo.spc.SPCApi.MonitorFilter" %>

<%@include file="nav.jsp"%>
<style type="text/css">
.tabactive>li.active {
	font-weight: bolder;
	font-size: 1.2em;
}
<%
SPCApi.SPCCounter.initCounters();
Map<String,List<MonitorFilter>> spcMonitorMap =SPCApi.SPCCounter.MONITOR_MAP;
String item = StringUtils.isBlank(request.getParameter("item"))?"":request.getParameter("item");

%>
</style>
<div id="page">
	<h2>Smarty Proxy Dashboard</h2>
	<div style="margin-bottom: 0px" class="container">
		<div class="row">
			<ul id="vtab" class="nav nav-tabs nav-stacked tabactive span2">
				<%
				    List<String> keys = new java.util.ArrayList(spcMonitorMap.keySet());
				    java.util.Collections.sort(keys);
			        for(Object key : keys){
			        	String spcEndpoint = (String)key;
			        	String splits[] = spcEndpoint.split("\\.");
			        	String tabName = "";
			        	if(splits.length == 6){
			        		if(StringUtils.containsIgnoreCase(spcEndpoint, "qa")){
			        			tabName = splits[2]+"_qa";
			        		}else if(StringUtils.containsIgnoreCase(spcEndpoint, "eaz")){
			        			tabName = splits[3]+"_eaz";
			        		}else{
			        			tabName = splits[2];
			        		}
			        	}else{
			        		if(StringUtils.containsIgnoreCase(spcEndpoint, "rnoaz")){
			        			tabName = splits[0].replaceAll("spc", "");
			        		}else{
			        			tabName = splits[2];
			        		}
			        	}
			        	tabName = tabName.toUpperCase();
			        	String id = StringUtils.join(splits, "");
			        	%>
				<li><a href="#<%=id%>"
					data-toggle="pill"><%=tabName%></a></li>
				<%
			        }
			        %>
			</ul>
			<div class="tab-content span10" id="tabcontent">
				<%
			       for(String key : keys){
			    	 Iterator<MonitorFilter> iterator = spcMonitorMap.get(key).iterator();
			    	 LOG.INFO(this, "hightGraph for key "+key+" with size "+spcMonitorMap.get(key).size());
			    	 String id = StringUtils.join(key.split("\\."), "");
			    %>
				<div class="tab-pane" id="<%=id%>">
					<div class="row">
						<%
					      while(iterator.hasNext()){
					    	  MonitorFilter tmpDetail = iterator.next();
					    	  LOG.INFO(this,"graph for "+tmpDetail.getCounterName());
					    %>
						<div class="span5">
							   <% 
					    	    Chart c = new Chart("counter", tmpDetail.getCounterName());
                                c.generate(out);
                               %>
						</div>
						  <% 
					      }
					      %>
					</div>
				</div>
				<%
			       }
			    %>


			</div>
		</div>

	</div>

</div>

<script type="text/javascript">

$(function(){
	var item = '<%=item%>';
	if(item == ''){
		$("#vtab li:first").addClass("active");
		$("#tabcontent div:first").addClass("active");
	}else{
		$("#vtab li").each(function(){
			$(this).removeClass("active");
		});
		$("#tabcontent div").each(function(){
			$(this).removeClass("active");
		});
		$("a[href='#"+item+"']").parent().addClass("active");
		$("#"+item).addClass("active");
	}
	
	
});

</script>