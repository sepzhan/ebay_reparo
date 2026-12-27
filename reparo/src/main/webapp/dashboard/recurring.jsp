<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="recurring" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2063136,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>

    function saveComments(assetid, value){
    	
    	
    	$.ajax({
            type:"POST",
            url :"/reparo/assets/saverecurringcomments",
            data: JSON.stringify({'comments':value,'assetid':assetid}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('comments change save failed on asset '+assetid);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
    	
    }
</script>
<div class="resultdata">
<% if (result == null) { %>
     <b>No faulty assets found/indexed.</b>
<% } else { %>
    <span style="float:right"><small>
    Trace BreakFix, LiveBreakFix open or 
    created in the past <%=PaasContext.getProperty("trace.find.daysOld")%> days.
    </small></span>
    <div class="content-box" style="height:440px !important">
                    <div class="content-box-header">
                        Recurring Assets Overview
                    </div>
                    <div class="row-fluid">
                        <div class="container-fluid content-box-main">
                            <div class="span6 box">
                                <div class="box-header">
                                    <i class="icon-align-justify"></i>
                                    Recurring Times
                                </div>
                                <div class="box-content">
                                    <div class="content-inner">
                                        <div class="adoption">
                                            
                                            <div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%=result.getMetadata().get("tickets")%></div>
                                                <p>Tickets</p>
                                            </div>
                                            
                                        </div>
                                        <div id="recurringChart" style="height:250px;" data-highcharts-chart="7">
									       <script type='text/javascript'>
												 Highcharts.chart('recurringChart', {
												    chart: {
												        plotBackgroundColor: null,
												        plotBorderWidth: null,
												        plotShadow: false,
												        type: 'pie'
												    },
												    title: {
												        text: 'Recurring Times in last <%=PaasContext.getProperty("trace.find.daysOld")%> days.'
												    },
												    tooltip: {
												        pointFormat: '{series.name}: <b>{point.percentage:.1f}%</b>'
												    },
												    plotOptions: {
												        pie: {
												            allowPointSelect: true,
												            cursor: 'pointer',
												            dataLabels: {
												                enabled: true,
												                format: '<b>{point.name}</b>: {point.percentage:.1f} %',
												                style: {
												                    color: (Highcharts.theme && Highcharts.theme.contrastTextColor) || 'black'
												                }
												            }
												        }
												    },
												    series: [{
												        name: 'times',
												        colorByPoint: true,
												        data: [
												        	<% Entity entity = result.getResult().get(0);
												            List<Entity> recurringStatus = entity.getChildren("recurring");
												            for(Entity e : recurringStatus){
												        %>
												        	{
												        	name:'<%=e.get("recurring")%>',
												        	y:<%=e.get("num")%>
												        },
												        <% } %>]
												    }]
												});
										</script>
                                        </div>
                                    </div>
                                </div>
                            </div>
                            <div class="span6 box">
                                <div class="box-header">
                                    <i class="icon-list"></i>
                                    Recurring Reasons
                                </div>
                                <div class="box-content">
                                    <div class="content-inner">
                                        <div class="adoption">
                                            
                                            <div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%=result.getMetadata().get("reasonCount")%></div>
                                                <p></p>
                                            </div>
                                            
                                        </div>
                                        <div id="reasonChart" style="height:250px;" data-highcharts-chart="8">
                                            <script type='text/javascript'>
                                                 Highcharts.chart('reasonChart', {
                                                    chart: {
                                                        plotBackgroundColor: null,
                                                        plotBorderWidth: null,
                                                        plotShadow: false,
                                                        type: 'pie'
                                                    },
                                                    title: {
                                                        text: 'Resolution distribution'
                                                    },
                                                    tooltip: {
                                                        pointFormat: '{series.name}: <b>{point.percentage:.1f}%</b>'
                                                    },
                                                    plotOptions: {
                                                        pie: {
                                                            allowPointSelect: true,
                                                            cursor: 'pointer',
                                                            dataLabels: {
                                                                enabled: true,
                                                                format: '<b>{point.name}</b>: {point.percentage:.1f} %',
                                                                style: {
                                                                    color: (Highcharts.theme && Highcharts.theme.contrastTextColor) || 'black'
                                                                }
                                                            }
                                                        }
                                                    },
                                                    series: [{
                                                        name: 'times',
                                                        colorByPoint: true,
                                                        data: [
                                                            <% 
                                                            List<Entity> reasonStatus = entity.getChildren("reason");
                                                            for(Entity e : reasonStatus){
                                                        %>
                                                            {
                                                            name:'<%=e.get("reason")%>',
                                                            y:<%=e.get("num")%>
                                                        },
                                                        <% } %>]
                                                    }]
                                                });
                                        </script>
                                        </div>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </div>
            </div>
            
    <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
    <td style="text-align:center"><b>Tickets</b><br/><div class="btn btn-small"><h4><%=result.getMetadata().get("tickets")%></h4></div></td>
    <td style="text-align:center"><b>Recurring more than 3 times</b><br/><div class="btn btn-small btn-danger"><h4><%=result.getMetadata().get("auditNum")%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Asset Id</th><th>Ticket number</th><th>Reason</th><th>Tickets</th><th>Title</th><th>Status</th><th>Pending On</th><th>Resolution Type</th><th>Resolution SubType</th></tr></thead><tbody>
    <%
    
    List<Entity> assetStatus = entity.getChildren("asset");
    for(Entity e : assetStatus){
        List<Entity> ticketslist = e.getChildren("tickets");
    %>
        <tr valign=top>
        <td nowrap rowspan=<%=e.getChildren("tickets").size()%>><%=e.getName()%></td>
        <td nowrap rowspan=<%=e.getChildren("tickets").size()%>>
            <%=e.getChildren("tickets").size()%>
        </td>
        <td nowrap rowspan=<%=e.getChildren("tickets").size()%>><textarea rows="10" onblur="saveComments('<%=e.getName()%>',this.value);"><%=e.get("reason")%></textarea></td>
        <%
        for(Entity t : ticketslist){
        %>
        <td nowrap><a target="_blank" href="<%=(StringUtils.isNotBlank(t.get("sctask_number")) ? (PaasContext.getProperty("snow.portal.uri") + t.get("sctask_number")) : (Entity.SNOW_SERVICE.equals(t.getService()) ? (PaasContext.getProperty("snow.transid.uri") + (StringUtils.isNotBlank(t.get("id"))?t.get("id"):t.get("sctask_number")))  : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + t.get("id"))))%>"><%=StringUtils.isNotBlank(t.get("sctask_number"))?t.get("sctask_number"):t.get("id")%></td>
        <td><div style="max-width: 400px;overflow:scroll;float:left"><%=t.get("title")%></div></td>        
        <td nowrap><%=t.get("status")%></td>
        <td nowrap><%=t.get("pending_on")%></td>
        <td nowrap><%=t.get("resolution")%></td>
        <td nowrap><%=t.get("resolution_subtype")%></td>
        </tr>
        <%
        }
        %>
        
    <% } %>
    </tbody></table>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
