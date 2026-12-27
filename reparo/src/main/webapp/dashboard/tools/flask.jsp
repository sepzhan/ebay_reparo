<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Salt Execution Management
        </div>
        <div class="box-table"><div class="content-inner">
        The Salt execution management facility utilizes the salt service to execute a blessed script on these assets. The job kicked off
        will show the each asset affected and the resulting output of the script.
        All assets must be running MiniOS or Production OS there's salt service enabled.
        Note: If a rack is specified, all assets in the rack will be executed against. For Production OS only ipmitool command allowed with local type.
        <br/><br/>
        <form method="POST" action="/reparo/flask/script"
        onsubmit="if($('#assets').val() == '') {alert('Please enter one or more assets or racks');return false}">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Racks or Assets</b><br/>(<%=PaasContext.getProperty("job.targets.max")%> assets max)</td><td>
            <textarea name="targets" class="span10" rows="12" placeholder="LVS:LVS01:01-100:99:99 or ASSET00999999" required></textarea>
            </td></tr>
        <tr valign=top><td><b>Type</b></td><td>
            <select name="type">
            <option value="remote">remote</option>
            <option value="local">local</option>
            <option value="git">git</option>
            <option value="wget">wget</option>
            </select>
            </td></tr>
        <tr valign=top><td><b>Script</b></td><td>
            <input type="text" name="command" class="input-xxlarge" placeholder="test.sh" style="position:relative;top:5px;width:400px;border:1px solid #ccc"/>
            <small>
            <a target=_blank href="http://installsvc.vip.phx.ebay.com/scripts/">(Remote Scripts)</a>
            </small>
            </td></tr>
        <tr valign=top><td><b>Arguments</b></td><td>
            <input type="text" name="args" class="input-xxlarge" style="position:relative;top:5px;width:400px;border:1px solid #ccc"/>
            </td></tr>
        <tr valign=top><td><b>ForcePxe</b></td><td>
        <input type="text" name="forcepxe" class="input-xxlarge" style="position:relative;top:5px;width:400px;border:1px solid #ccc"/>
        </td></tr>
        <tr valign=top><td>
            <div class="form-inline">
                <input type="checkbox" class="custom-control-input" id="useSalt" name="useSalt" style="position:relative;top:5px; width:auto!important; border:1px solid #ccc" value="True" disabled="disabled" checked>
                <label class="custom-control-label" for="useSalt" style="position:relative;top:5px;">
                    Use Salt
                    <img class="new-feature" start="2019-02-11"  style='height: 32px;length: 64px' src="/img/<%=PaasContext.getBuildId()%>/ui-new-feature.png" />
                </label>
            </div>
        </td><td><b></b></td></tr>
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Execute Script">
        </form>
        <br/>
        <b>Samples...</b>
        <table class="table table-condensed table-striped">
        <tr><th>Type</th><th>Script</th><th>Args</th></tr>
        <tr><td>local</td><td>reboot</td></tr>
        <tr><td>local</td><td>facts.sh</td><td>--upload</td></tr>
        <tr><td>local</td><td>ipmitool</td><td>bmc reset cold</td></tr>
        <tr><td>remote</td><td>flash_dell_p1g1_lsi9260_0073.sh</td><td></td></tr>
        <tr><td>remote</td><td>flash_dcs7100s_bmc_local.sh</td><td></td></tr>
        <tr><td>git</td><td>https://git.vip.ebay.com/HE master DRAM_Testing ./DRAM_Testing/default/memtester.sh</td><td></td></tr>
        </table>
        </div></div>
    </div>
</div>
<%@include file="../../apifooter.jsp"%>
