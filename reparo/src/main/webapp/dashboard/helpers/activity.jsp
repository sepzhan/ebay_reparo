<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingManager" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%
String mtype = null;
String mlabel = null;
StringBuffer lockedby = new StringBuffer();;
Entity mentity = null;
if (pageContext.getAttribute("server") != null) {
    mtype = "Server";
    mentity = (Entity)pageContext.getAttribute("server");
    mlabel = mentity.getName();
    lockedby.append(mentity.contains(StateConstants.LOCKED_BY) ? mentity.get(StateConstants.LOCKED_BY) : "");
} 
if (pageContext.getAttribute("asset") != null) {
    mtype = "Asset";
    mentity = (Entity)pageContext.getAttribute("asset");
    mlabel = mentity.getName();
    lockedby.append(mentity.contains(StateConstants.LOCKED_BY) ? mentity.get(StateConstants.LOCKED_BY) : "");
} else if (pageContext.getAttribute("rack") != null) {
    mtype = "Rack";
    mentity = (Entity)pageContext.getAttribute("rack");
    mlabel = mentity.getName();
    lockedby.append(mentity.contains(StateConstants.LOCKED_BY) ? mentity.get(StateConstants.LOCKED_BY) : "");
} else if (pageContext.getAttribute("app") != null) {
    mtype = "App";
    mentity = (Entity)pageContext.getAttribute("app");
    mlabel = (String)pageContext.getAttribute("label");
} else if (pageContext.getAttribute("az") != null) {
    mtype = "C3AZ";
    mentity = (Entity)pageContext.getAttribute("az");
    mlabel = mentity.getName();
    lockedby.append(mentity.contains(StateConstants.LOCKED_BY) ? mentity.get(StateConstants.LOCKED_BY) : "");
}


List<Entity> messages = (List<Entity>)pageContext.getAttribute("messages");
%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <img style="vertical-align:text-top" height="16" width="16" src="/img/rss.png"> Activity
            <% if ((mentity != null) && MessagingManager.MESSAGING_ENABLE) { %>
                <span style="float:right">
                <a title="Add activity message" href="#sendmessage" data-toggle="modal"><i class="icon-edit"></i><small>add message</small></a>
                </span>
            <% } %>
        </div>
       <div class="box-table">
            <div class="content-inner">
            <% if (!StringUtils.isBlank(lockedby.toString())) { %>
                <div class="alert alert-warning"><i class="icon-star"></i> <b>Current activity:</b> <font color="#000000"><%=lockedby.toString()%></font></div>
            <% } %>
            <table class="table table-condensed"><thead>
                <tr><th>Date</th><th>Message</th></tr>
            </thead>
            <tbody>
            <%
            if (messages != null && messages.size() > 0) {
                for (Entity msg : messages) {
            %>
                    <tr><td nowrap width="10%"><small><%=msg.get("date")%></small></td>
                    <td><%=MessagingUtil.format(msg.get("message"))%></td></tr>
            <% 
                } 
            } else { 
            %>
                <tr><td colspan=6>No activity found.</td></tr>
            <% } %>
            </tbody></table>
            </div>
        </div>
    </div>
    <div class="modal fade hide" id="sendmessage">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Add Activity Message</h3>
        </div>
        <div class="modal-body">
        <form id="d-form" onSubmit="sendMessage();return false;">
            <table border=0 cellpadding=2 cellspacing=2>
            <tr><td><b>Category</b></td>
                <td>msg</td></tr>
            <tr><td><b>Entity</b></td>
                <td><%=mtype%> <%=mlabel%></td></tr>
            <tr><td colspan=2><input placeholder="activity message..." id="message" type="text" class="input-xxlarge" maxlength="120" name="message" value=""></td></tr>
            </table>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="sendMessage()">Send</a>
        </div>
    </div>
    <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        function sendMessage() {
            $('#sendmessage').modal('hide');
            handleSuccess("Adding activity message, please wait one moment...");
            hideContainer('ErrorPanelDiv');
            SS.call("messaging/send",
                {   'id': '<%=mlabel%>',
                    'type': '<%=mtype%>',
                    'category': 'msg',
                    'message': $('#message').val() },
                updateCB);
        }
    </script>
