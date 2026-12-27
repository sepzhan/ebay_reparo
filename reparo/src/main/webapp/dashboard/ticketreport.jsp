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
    Ticket report not available.
<% 
} else {
    Entity ticketreport = result.getSingle();
    Entity tickets = ticketreport.getSingleChild("tickets");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-file"></i> Breakfix Ticket Report for <%=ticketreport.get("startDate")%>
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
            <tr><td nowrap><b>Total Breakfix Tickets</b></td>
                <td style="text-align:center;background:#ffffcc"><b><%=tickets.get("Opened")%></b></td>
                <td style="text-align:center"><b><%=tickets.get("7Opened")%></b></td>                        
                <td style="text-align:center;background:#eeffff"><b><%=tickets.get("MonthOpened")%></b></td>                	
                <td style="text-align:center;background:#efefef"><b><%=tickets.get("AllOpened")%></b></td>
            </tr>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Ticket Detail by Manufacturer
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
            TreeSet<String> sorted = new TreeSet(ticketreport.getChildrenKeys());
            for (String manufacturer : sorted) {
                Entity ticket = ticketreport.getSingleChild(manufacturer);
                if ("tickets".equals(ticket.getType()) || 
                    "fault".equals(ticket.getType()) ||
                    "user".equals(ticket.getType())) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=manufacturer%></b>
                		<span style ="float:right"><a href="/reparo/tickets/ticketreport?manufacturer=<%=manufacturer%>"><i class="icon-filter"></i></a> </span>
                	</td>
                    <td style="text-align:center;background:#ffffcc"><b><%=ticket.get("mtickets")%></b></td>                                             
                    <td style="text-align:center"><b><%=ticket.get("7mtickets")%></b></td>                                                   
               		<td style="text-align:center;background:#eeffff"><b><%=ticket.get("Monthmtickets")%></b></td>                   	
                    <td style="text-align:center;background:#efefef"><b><%=ticket.get("Allmtickets")%></b></td>
                 </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-pencil"></i> Fault Codes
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
            sorted = new TreeSet(ticketreport.getChildrenKeys());
            for (String faultname : sorted) {
                Entity failure = ticketreport.getSingleChild(faultname);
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
            sorted = new TreeSet(ticketreport.getChildrenKeys());
            for (String userkey : sorted) {
                Entity user = ticketreport.getSingleChild(userkey);
                if (!"user".equals(user.getType())) {
                    continue;
                }
            %>
                <tr><td nowrap><b><%=userkey%></b></td>
                    <td style="text-align:center;background:#ffffcc"><b><%=user.get("utickets")%></b></td>
                    <td style="text-align:center"><b><%=user.get("7utickets")%></b></td>                          
                	<td style="text-align:center;background:#eeffff"><b><%=user.get("Monthutickets")%></b></td>
                    <td style="text-align:center;background:#efefef"><b><%=user.get("Allutickets")%></b></td>
                </tr>
            <% } %>
            </table>
            </div>
        </div>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
