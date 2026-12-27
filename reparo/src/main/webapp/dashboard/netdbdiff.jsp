<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.test.CMSUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null || result.getTotalNum() != 1) {
%>
    <b>Object not found in either CMS or NetDB.</b>
<% 
} else {
    Entity metadata = result.getMetadata();
    Entity diff = result.getSingle();
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            NetDB <i class="icon-retweet"></i> CMS DIFF <%=it.getId()%> <%=it.getLabel()%>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed"><tbody>
            <% if (!"*".equals(it.getLabel())) { %>
                <tr valign=top><td nowrap>Browse</td><td>
                    <a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=it.getLabel()%>">CMS</a>
                    &nbsp; 
                    <b>NetDB</b>
                </td></tr>
            <% } %>
            <% if (metadata != null) { %>
                <% for (String key : new TreeSet<String>(metadata.getKeys())) { %>
                    <tr valign=top><td nowrap><%=key%></td><td style="max-width:700px;word-wrap:break-word">
                        <% if ("CMS-Query".equals(key)) { %>
                            <a target=_blank href="<%=PaasContext.getProperty("cms.uri")%>/repositories/<%=PaasContext.getProperty("cms.repo")%>/branches/<%=PaasContext.getProperty("cms.branch")%>/query/<%=ServletUtils.urlEncode(metadata.get(key))%>"><%=metadata.get(key)%></a>
                        <% } else if ("NetDb-Query".equals(key)) { %>
                            <a target=_blank href="<%=metadata.get(key)%>"><%=metadata.get(key)%></a>
                        <% } else { %>
                            <%=metadata.get(key)%>
                        <% } %>
                    </td></tr>
                <% } %>
            <% } %>
            </tbody></table>
            <% if (diff.hasChildren()) {
            	List<Entity> netdb = diff.getChildren("odb");
            	List<Entity> cms = diff.getChildren("cms");
            	int i =0;
            	for (Entity centity : cms) {
            		Entity nentity = netdb.get(i);
            		i++;
            %>
            <b>Switch : <%=centity.getName() %></b>
            <table id="dTable" class="tablesorter table table-bordered table-condensed">
                <thead><tr><th></th><th>Attribute</th><th>NetDB</th><th>CMS</th></tr></thead>
                <tbody>
                <tr <%=(nentity.getName().equals(centity.getName()) ? "" : "class='alert-error'")%> valign=top>
                <td>0</td><td nowrap><b>_name</b></td>
                <td style="max-width:400px;word-wrap:break-word"><%=nentity.getName()%></td>
                <td style="max-width:400px;word-wrap:break-word"><%=nentity.getName()%></td></tr>
                <% 
                int row = 0;
                for (String key : nentity.getKeys()) {
                	if (key.equalsIgnoreCase("query")) {
                		continue;
                	}
                    row++;
                    boolean rowdiff = false;
                    String odbval = nentity.get(key);
                    String cmsval = (centity != null) ? centity.get(key) : null;
                    if (StringUtils.isBlank(odbval)) {
                        rowdiff = !StringUtils.isBlank(cmsval);
                    } else if (StringUtils.isBlank(cmsval)) {
                        rowdiff = true;
                    } else {
                        rowdiff = !odbval.trim().equalsIgnoreCase(cmsval.trim());
                    }
                %>
                    <tr <%=(rowdiff ? "class='alert-error'" : "")%> valign=top>
                    <td><%=row%></td><td nowrap><b><%=key%></b></td>
                    <td style="max-width:400px;word-wrap:break-word"><%=StringUtils.defaultString(odbval)%></td>
                    <td style="max-width:400px;word-wrap:break-word"><%=StringUtils.defaultString(cmsval)%></td></tr>
                <% } %>
                </tbody>
            </table>
            
            <% }
            } %>
                
            </div>
        </div>
    </div>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
