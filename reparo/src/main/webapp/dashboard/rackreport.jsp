<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="reports" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null || result.getSingle() == null || result.getSingle().getChildrenKeys() == null) {
%>
    Rack report not available.
<% 
} else {
    Entity rackreport = result.getSingle();
    Entity jobs = rackreport.getSingleChild("jobs");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-file"></i> Rack Report for <%=rackreport.get("startDate")%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th style="text-align:center;background:#ffffcc">Last Day</th>
            <th style="text-align:center">Last Week</th>
            <th style="text-align:center;background:#eeffff">Last Month</th>   
            <th style="text-align:center;background:#efefef">Since 4/2014</th>	
            </tr>
            <tr><td nowrap><b>ValidateRack Jobs Completed</b></td>
                <td style="text-align:center;background:#ffffcc"><b><%=jobs.get("completed")%></b></td>
                <td style="text-align:center"><b><%=jobs.get("7completed")%></b></td>                        
                <td style="text-align:center;background:#eeffff"><b><%=jobs.get("Monthcompleted")%></b></td>                	
                <td style="text-align:center;background:#efefef"><b><%=jobs.get("Allcompleted")%></b></td>
            </tr>
            <tr><td nowrap><b>ValidateRack Jobs Failed</b></td>
                <td style="text-align:center;background:#ffffcc"><b><%=jobs.get("errored")%></b></td>
                <td style="text-align:center"><b><%=jobs.get("7errored")%></b></td>                        
                <td style="text-align:center;background:#eeffff"><b><%=jobs.get("Montherrored")%></b></td>                	
                <td style="text-align:center;background:#efefef"><b><%=jobs.get("Allerrored")%></b></td>
            </tr>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Job Detail by Manufacturer
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th style="text-align:center;background:#ffffcc">Last Day</th>
            <th style="text-align:center">Last Week</th>			
            <th style="text-align:center;background:#eeffff">Last Month</th>   
            <th style="text-align:center;background:#efefef">Since 4/2014</th>	
			</tr>
            <% 
            TreeSet<String> sorted = new TreeSet(rackreport.getChildrenKeys());
            for (String manufacturer : sorted) {
                Entity job = rackreport.getSingleChild(manufacturer);
                if ("jobs".equals(job.getType()) || 
                    "fault".equals(job.getType()) ||
                    "user".equals(job.getType())) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=manufacturer%></b>
                		<span style ="float:right"><a href="/reparo/racks/rackValidationReport?manufacturer=<%=manufacturer%>"><i class="icon-filter"></i></a> </span>
                	</td>
                    <td style="text-align:center;background:#ffffcc"><b>
                    	<span class="alert-success"><%=job.get("completed")%></span> /
                        <span class="alert-error"><%=job.get("errored")%></span>
                    </b></td>                                             
                    <td style="text-align:center"><b>
                    	<span class="alert-success"><%=job.get("7completed")%></span> /
                        <span class="alert-error"><%=job.get("7errored")%></span>
                    </b></td>                                                   
               		<td style="text-align:center;background:#eeffff"><b>
               			<span class="alert-success"><%=job.get("Monthcompleted")%></span> /
                        <span class="alert-error"><%=job.get("Montherrored")%></span>
               		</b></td>                   	
                    <td style="text-align:center;background:#efefef"><b>
                    	<span class="alert-success"><%=job.get("Allcompleted")%></span> /
                        <span class="alert-error"><%=job.get("Allerrored")%></span>
                    </b></td>
                 </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Failed Asset Count by Fault Code
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th style="text-align:center;background:#ffffcc">Last Day</th>
            <th style="text-align:center">Last Week</th>
            <th style="text-align:center;background:#eeffff">Last Month</th>   
           	<th style="text-align:center;background:#efefef">Since 4/2014</th>	
            </tr>
            <% 
            sorted = new TreeSet(rackreport.getChildrenKeys());
            for (String faultname : sorted) {
                Entity failure = rackreport.getSingleChild(faultname);
                if (!"fault".equals(failure.getType())) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=faultname%></b></td>
                    <td style="text-align:center;background:#ffffcc"><b><%=failure.get("failed")%></b></td>
                    <td style="text-align:center"><b><%=failure.get("7failed")%></b></td>                         
                	<td style="text-align:center;background:#eeffff"><b><%=failure.get("Monthfailed")%></b></td>
                    <td style="text-align:center;background:#efefef"><b><%=failure.get("Allfailed")%></b></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> User Activity
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><th></th>
            <th style="text-align:center;background:#ffffcc">Last Day</th>
            <th style="text-align:center">Last Week</th>            
            <th style="text-align:center;background:#eeffff">Last Month</th>   
            <th style="text-align:center;background:#efefef">Since 4/2014</th>	            
            </tr>
            <% 
            sorted = new TreeSet(rackreport.getChildrenKeys());
            for (String userkey : sorted) {
                Entity user = rackreport.getSingleChild(userkey);
                if (!"user".equals(user.getType())) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=userkey%></b></td>
                    <td style="text-align:center;background:#ffffcc"><b><%=user.get("jobs")%></b></td>
                    <td style="text-align:center"><b><%=user.get("7jobs")%></b></td>                          
                	<td style="text-align:center;background:#eeffff"><b><%=user.get("Monthjobs")%></b></td>
                    <td style="text-align:center;background:#efefef"><b><%=user.get("Alljobs")%></b></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
