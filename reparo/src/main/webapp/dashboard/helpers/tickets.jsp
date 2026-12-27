<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%
if (pageContext.getAttribute("tickets") != null) {
    List<Entity> tickets = (List<Entity>)pageContext.getAttribute("tickets");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-tags"></i> Tickets
        </div>
       <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed"><thead>
                <tr><th>Status</th><th>Ticket</th><th>Type</th><th>Assignee</th><th>Pending On</th>
                    <th>Title</th><th>SLA Date</th>
            </thead>
            <tbody>
            <%
            if (tickets != null && tickets.size() > 0) {
                for (Entity ticket : tickets) {
                    boolean outofsla = "true".equals(ticket.get("outofsla"));
                    boolean resolved = "true".equals(ticket.get("resolved"));
            %>
                    <tr valign=top><td nowrap>
                        <% if ("true".equals(ticket.get("resolved"))) { %>
                            <span class="alert-success">Resolved</span>
                        <% } else { %>
                            <span class="alert-info">Open</span>
                        <% } %>
                    </td>
                    <td nowrap>
                    <a target="_blank" href="<%=(StringUtils.startsWithIgnoreCase(ticket.get("sctask_number"),"SCTASK") ? (PaasContext.getProperty("snow.portal.uri") + ticket.get("sctask_number")) : (Entity.SNOW_SERVICE.equals(ticket.getService()) ? (PaasContext.getProperty("snow.transid.uri") + (StringUtils.isNotBlank(ticket.get("id"))?ticket.get("id"):ticket.get("sctask_number")))  : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + ticket.get("id"))))%>"><%=StringUtils.isNotBlank(ticket.get("sctask_number"))?ticket.get("sctask_number"):ticket.get("id")%></a>
                    </td>
                    <td nowrap><%=StringUtils.defaultString(ticket.get("type"))%></td>
                    <td nowrap><%=StringUtils.defaultString(ticket.get("assignee"))%></td>
                    <td nowrap><%=ticket.get("pendingon")%></td>
                    <td><%=ticket.get("title")%></td>
                    <td nowrap>
                        <span class="<%=(resolved ? "" : (outofsla ? "alert-error" : "alert-info"))%>">
                        <%=ticket.get("date")%></span>
                    </td></tr>
                <% } %>
            <% } else { %>
                <tr><td colspan=6>No tickets associated with rack.</td></tr>
            <% } %>
            </tbody></table>
            <small>*Default ticket SLA dates are creation date +9 business days.</small>
            </div>
        </div>
    </div>
<%
}
%>

<%
if (pageContext.getAttribute("chassistickets") != null) {
    List<Entity> tickets = (List<Entity>)pageContext.getAttribute("chassistickets");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-tags"></i> Chassis Tickets
        </div>
       <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed"><thead>
                <tr><th>Status</th><th>Ticket</th><th>Type</th><th>Assignee</th><th>Pending On</th>
                    <th>Title</th><th>SLA Date</th>
            </thead>
            <tbody>
            <%
            if (tickets != null && tickets.size() > 0) {
                for (Entity ticket : tickets) {
                    boolean outofsla = "true".equals(ticket.get("outofsla"));
                    boolean resolved = "true".equals(ticket.get("resolved"));
            %>
                    <tr valign=top><td nowrap>
                        <% if ("true".equals(ticket.get("resolved"))) { %>
                            <span class="alert-success">Resolved</span>
                        <% } else { %>
                            <span class="alert-info">Open</span>
                        <% } %>
                    </td>
                    <td nowrap>
                    <a target="_blank" href="<%=(StringUtils.startsWithIgnoreCase(ticket.get("sctask_number"),"SCTASK") ? (PaasContext.getProperty("snow.portal.uri") + ticket.get("sctask_number")) : (Entity.SNOW_SERVICE.equals(ticket.getService()) ? (PaasContext.getProperty("snow.transid.uri") + (StringUtils.isNotBlank(ticket.get("id"))?ticket.get("id"):ticket.get("sctask_number")))  : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + ticket.get("id"))))%>"><%=StringUtils.isNotBlank(ticket.get("sctask_number"))?ticket.get("sctask_number"):ticket.get("id")%></a>
                    </td>
                    <td nowrap><%=StringUtils.defaultString(ticket.get("type"))%></td>
                    <td nowrap><%=StringUtils.defaultString(ticket.get("assignee"))%></td>
                    <td nowrap><%=ticket.get("pendingon")%></td>
                    <td><%=ticket.get("title")%></td>
                    <td nowrap>
                        <span class="<%=(resolved ? "" : (outofsla ? "alert-error" : "alert-info"))%>">
                        <%=ticket.get("date")%></span>
                    </td></tr>
                <% } %>
            <% } else { %>
                <tr><td colspan=6>No tickets associated with rack.</td></tr>
            <% } %>
            </tbody></table>
            <small>*Default ticket SLA dates are creation date +9 business days.</small>
            </div>
        </div>
    </div>
<%
}
%>

<%
if (pageContext.getAttribute("racktickets") != null) {
    List<Entity> tickets = (List<Entity>)pageContext.getAttribute("racktickets");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-tags"></i> Rack Tickets
        </div>
       <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed"><thead>
                <tr><th>Status</th><th>Ticket</th><th>Type</th><th>Assignee</th><th>Pending On</th>
                    <th>Title</th><th>SLA Date</th>
            </thead>
            <tbody>
            <%
            if (tickets != null && tickets.size() > 0) {
                for (Entity ticket : tickets) {
                    boolean outofsla = "true".equals(ticket.get("outofsla"));
                    boolean resolved = "true".equals(ticket.get("resolved"));
            %>
                    <tr valign=top><td nowrap>
                        <% if ("true".equals(ticket.get("resolved"))) { %>
                            <span class="alert-success">Resolved</span>
                        <% } else { %>
                            <span class="alert-info">Open</span>
                        <% } %>
                    </td>
                    <td nowrap>
                    <a target="_blank" href="<%=(StringUtils.startsWithIgnoreCase(ticket.get("sctask_number"),"SCTASK") ? (PaasContext.getProperty("snow.portal.uri") + ticket.get("sctask_number")) : (Entity.SNOW_SERVICE.equals(ticket.getService()) ? (PaasContext.getProperty("snow.transid.uri") + (StringUtils.isNotBlank(ticket.get("id"))?ticket.get("id"):ticket.get("sctask_number")))  : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + ticket.get("id"))))%>"><%=StringUtils.isNotBlank(ticket.get("sctask_number"))?ticket.get("sctask_number"):ticket.get("id")%></a>
                    </td>
                    <td nowrap><%=StringUtils.defaultString(ticket.get("type"))%></td>
                    <td nowrap><%=StringUtils.defaultString(ticket.get("assignee"))%></td>
                    <td nowrap><%=ticket.get("pendingon")%></td>
                    <td><%=ticket.get("title")%></td>
                    <td nowrap>
                        <span class="<%=(resolved ? "" : (outofsla ? "alert-error" : "alert-info"))%>">
                        <%=ticket.get("date")%></span>
                    </td></tr>
                <% } %>
            <% } else { %>
                <tr><td colspan=6>No tickets associated with rack.</td></tr>
            <% } %>
            </tbody></table>
            <small>*Default ticket SLA dates are creation date +9 business days.</small>
            </div>
        </div>
    </div>
<%
}
%>
