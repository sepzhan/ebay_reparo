<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Set" %>
<%@page import= "java.util.Iterator" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="capaddlimits" />
</jsp:include>
<%
	
			EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
			EntityResult result = it.getResult();
			List<Entity> entities=result.getResult();
			String az=entities.get(0).getName();
			Entity hypervisors=entities.get(1).getSingleChild("data");
			
			StringBuffer series=new StringBuffer();
			if (hypervisors!=null && hypervisors.getKeys() !=null && hypervisors.getKeys().size()>0){
				Set<String> skus=hypervisors.getKeys();
				Iterator itr=skus.iterator();
				//show total only there is no sku aggregation
				boolean showTotal=(skus.size()<=1);
				int i=0;
				series.append("[");
				while (itr.hasNext()){
				    String sku=(String)itr.next();
				    String skuDisplay=sku;
				    if ("total".equalsIgnoreCase(sku)){
				        if (showTotal){
				    		skuDisplay="all skus";
				    	}else{
				    		continue;
				    	}
				    }
				    if (i>0){
				    series.append(",");
				    }
					series.append("{").append("name:'").append(skuDisplay).append("'").append(",").append("type:").append("'column',").append("data:[").append(hypervisors.get(sku)).append("]}");
					i++;
				}
				series.append("]");
			}else{
				series.append("[]");
			}
			
			//for jobs
			List<Entity> jobEntity=entities.get(2).getChildren("data");
	
%>
 <div class="content-box map-box" style="height:380px !important">
	<div class="content-box-header">
          <%=az%> Hypervisor Cap-Add Report (Last 30 days)
	</div>
	<div id='chartCapAdd' style='min-width: 300px; height:300px; margin: 0 auto'></div>				
</div>

<%if(jobEntity != null && jobEntity.size() > 0) { %>
	<div><table class="table table-condensed table-nonfluid"><tbody><tr>
   	<br/><font size="4"><b>Cap-Add Jobs</b></font>
    </tr></tbody></table>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=jobEntity.size()%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>JOB</th><th nowrap>Target</th>
        <th nowrap>Owner</th><th>Status</th><th>StartTime</th><th>EndTime</th>
    </tr></thead><tbody>
    <%
    for (Entity entity : jobEntity) {
        pageContext.setAttribute("entity", entity);
    %>
        <tr valign=top>
        <td><a onClick="$('body').addClass('loading');" href="/reparo/jobs/details/<%=entity.get("jobid")%>">AddCapacityJob</a></td>
        <td><%=StringUtils.defaultString(entity.get("target")) %></td>
        <td><%=StringUtils.defaultString(entity.get("owner")) %></td>
        <td nowrap><%=StringUtils.defaultString(entity.get("status")) %></td>
        <td nowrap><%=StringUtils.defaultString(entity.get("starttime")) %></td>
        <td><%=StringUtils.defaultString(entity.get("endtime")) %></td>
        </tr>
    <% } %>
    </tbody></table>


<%} %>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
$( window).on("load",function() { 
		$('#chartCapAdd').highcharts({
			title: {text:''},
			chart: {zoomType: 'xy', type: 'column' },
			legend: {layout: 'vertical',align: 'right',x: -30,verticalAlign: 'top',y: 25,floating: true,backgroundColor: '#FFFFFF'},
			tooltip: {shared: true },
			plotOptions: {
            column: {
                stacking: 'normal',
                dataLabels: {
                    enabled: true,
                    color: (Highcharts.theme && Highcharts.theme.dataLabelsColor) || 'white'
                }
            }
        },
			xAxis: { type: 'datetime', 
			         labels: {
                     	format: '{value:%Y-%m-%d}',
                     	rotation: 45,
                     	align: 'left'
            		}
			},
			yAxis: [{ labels: { format: '{value}', 
					  style: { color: '#990033' } },
					  title: { text: ''}, min: 0 }],
			series: <%=series.toString()%>
			});
});


</script>
