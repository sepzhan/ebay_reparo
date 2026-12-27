<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.json-2.3.min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/handlebars-1.0.rc.1.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparoapi.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparoui.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparoutil.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparochart.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparohb.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/d3.v3.min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery-ui.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.scrollTo-1.4.2-min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.tablesorter.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.steps.min.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.uitablefilter.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.multifilter.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/savelist.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/feedlist.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/roverlv.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.validate.min.js"></script>

<script type="text/javascript">
var site_url = window.location.protocol + '//' + window.location.hostname + (window.location.port ? ':' + window.location.port : '') + '/reparo/';

// Global Variables:
var SS = null;		        // Global Mobile object used in this application

function setDebug(debug) {
    SS.debug = debug;
    if (debug) {
        showContainer('DebugPanelDiv');
    } else {
        hideContainer('DebugPanelDiv');
    }
    SS.saveState();
}
function hideContainer(id) {
    var cont = document.getElementById(id);
    if (cont)
        cont.style.display = 'none';
}
function showContainer(id) {
    var cont = document.getElementById(id);
    if (cont)
        cont.style.display = 'block';
}
function overlayContainer(id) {
    var cont = document.getElementById(id);
    if (cont)
        cont.className = 'overlay';
}
function uncoverContainer(id) {
    var cont = document.getElementById(id);
    if (cont)
        cont.className = '';
}

function searchCB(ss, method) {
    if (!REPAROUI.hasResult(ss)) {
    	var searchval = $('#Search').val().trim();
        var finder = '';
		if (REPAROUTIL.validateAsset(searchval)) {
            finder = "Asset";
		} else if (REPAROUTIL.validateRack(searchval)) {
            finder = "Rack";
		} else if (REPAROUTIL.validateIP(searchval)) {
            finder = "IP";
		} else if (REPAROUTIL.validateFQDN(searchval)) {
            finder = "Host";
        } else if (REPAROUTIL.validateLocation(searchval)) {
            finder = "Rack Location";
		} else {
            finder = "Asset(Tag/SN)";
        }

        if (finder != '') {
			$("#SearchResults").html('<div class="alert alert-info">Go to Non-Stratus ' + finder + ' <b> <a href="/reparo/go/' + searchval + '">'+searchval+'</a></b></div><br/>');
			showContainer("SearchData");
	        return;
		} else {
			$("#SearchResults").html('<div class="alert alert-error">No results found for <b>' + ss.JSON.label + '</b></div><br/>');
			showContainer("SearchData");
	        return;
		}       
    }
    $("#SearchTime").html('<small>Last Indexed: ' + REPAROUI.formatVal('indexTime', ss.JSON.result.indexTime) + '</small>');
    var source = $("#searchTemplate").html();
    var template = Handlebars.compile(source);
    $("#SearchResults").html(template({ ss:ss, result: ss.JSON.result, results: ss.JSON.result.result }));
    $("#sTable").tablesorter();
    showContainer("SearchData");
}
function doSearch() {
    var q = $('#Search').val();
    if (q !== undefined && q.length >= 2) {
        SS.call('search/typeahead/' + q, {}, searchCB);
        REPAROUTIL.trackApp(2062655,
            '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
    } else {
        $('#SearchResults').html('');
        hideContainer("SearchData");
    }
}

// Function handleUpdate() handles all response messages from the REPARO service.
// Whenever the reparoapi receives a response to an AJAX/JSON request, it fires 
// the onupdate event.  This method handles each onupdate event.
function handleUpdate(methodName, methodFunc) {
    if (SS.JSON) {
        if (SS.JSON.status !== undefined && SS.JSON.status.status != "OK" &&
            SS.JSON.status.action != "manifestsApprove") {
            statusCB(SS, methodName);
        } else {
            methodFunc(SS, methodName);
            $("[rel=popover]").popover();
        }
        $('tbody tr').hover(function(){  
            $(this).find('td').addClass('hovered');  
        }, function(){  
            $(this).find('td').removeClass('hovered');  
        });  

        $("#pagedebug").prop('checked', SS.debug);
        $("#pageresults option[value='"+SS.results+"']").prop('selected', true);
        $('#filter').keyup(function(event) {
            //if esc is pressed or nothing is entered
            if (event.keyCode == 27 || $(this).val() == '') {
                //if esc is pressed we want to clear the value of search box
                $(this).val('');

                //we want each row to be visible because if nothing
                //is entered then all rows are matched.
                $('tbody tr').removeClass('visible').show().addClass('visible');
            }
            else {
                $.uiTableFilter($('#dTable'), $(this).val());
            }
        });
    }
}
function handleRequest(methodName) {
    $("#HTTPRequest").html('<pre>' + REPAROUTIL.escapeHTML(SS.Request) + '</pre>');
    $("#HTTPResponse").html('');
}
function handleResponse(methodName) {
    if (SS.JSON.status !== undefined && SS.JSON.status.action !== undefined) {
        REPAROUI.goToAPI(SS.JSON.status.action);
    }
    $("#HTTPResponse").html('<pre>' + SS.Response + '</pre>');
}
function handleSuccess(successMessage) {
    var successContainer = document.getElementById("SuccessPanelDiv");
    successContainer.innerHTML = '<i class="icon-thumbs-up"></i> ' + successMessage;
    showContainer('SuccessPanelDiv');
}
function handleError(errorMessage) {
    var errorContainer = document.getElementById("ErrorPanelDiv");
    errorContainer.innerHTML = '<i class="icon-exclamation-sign"></i> ' + errorMessage;
    showContainer('ErrorPanelDiv');
    $("#DataResults").html('');
    $('.modal-window').removeClass('show').removeClass('modal-window').addClass('hide');$('div.modal-overlay').remove();
}
function handleAlert(alertMessage) {
    var alertContainer = document.getElementById("AlertPanelDiv");
    alertContainer.innerHTML = '<i class="icon-asterisk"></i> ' + alertMessage;
    showContainer('AlertPanelDiv');
}
function notifyOutage() {
    showContainer('OutagePanelDiv');
}
function setFilter(value){
	$("#filter").val(value);
	$.uiTableFilter($('#dTable'), value);
}

function statusCB(ss, method) {
    $("#DataResults").html(REPAROUI.formatStatus(ss, method, 'dTable'));
    $("#dTable").tablesorter({sortList: [[0,0]]});
}

// Function SSLoad() is called when the containing web page has completed 
// loading.  This function instantiates a single REPARO API
// object, sets the state of the object, attaches the appropriate event 
// handlers to this object, and then initializes the object. 
// This function also instantiates any view objects that are used to display 
// search results and other UI features.
function SSLoad() {
    REPAROHB.reparoHelpers();
	SS = new REPAROAPI(site_url);
    SS.username = '<%=request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>';
    SS.isAdmin = '<%=request.getAttribute(LoginUtil.AUTH_ISADMIN)%>';
	SS.attachEvent('onerror', 'handleError');
	SS.attachEvent('onalert', 'handleAlert');
	SS.attachEvent('onsuccess', 'handleSuccess');
	SS.attachEvent('onupdate', 'handleUpdate');
	SS.attachEvent('onrequest', 'handleRequest');
	SS.attachEvent('onresponse', 'handleResponse');
    SS.loadState();
    savedList.init();
    feedList.init();

    $('.btn').click(function(){
        $(this).toggleClass('loading disabled');
    });
    $(document).ready(function() {
        $(".dropdown-menu li.disabled").click(function() {
            return alert('This feature is disabled due to the current state of the asset.');
        });
    });
    $('#Search').focus();
    var delay = (function(){
        var timer = 0;
        return function(callback, ms){
            clearTimeout (timer);
            timer = setTimeout(callback, ms);
        };
    })();
    $('#Search').keydown(function () { 
        delay(function(){
            doSearch();
        }, 400);
    });
}
</script>
<div class="container-fluid" style="padding-top:5px">
  <div id="SuccessPanelDiv" style="display:none" class="alert alert-success"></div>
  <div id="ErrorPanelDiv" style="display:none" class="alert alert-error"></div>
  <div id="AlertPanelDiv" style="display:none" class="alert alert-notify"></div>
  <div id="OutagePanelDiv" style="display:none" class="alert alert-warning">
    <i class="icon-warning-sign"></i> The SEC is blocking production change requests.
        Operations such as faulty migrate or flex up should not be performed at this time.</div>
  <div class="diagnosticModal"></div>
  <%@include file="/notify.jsp"%>
  <script id="searchTemplate" type="text/x-handlebars-template">
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>Type</th><th></th><th></th>
        <th>COS</th><th>Description</th></tr></thead><tbody>
    {{#results}}
        {{#ifCond _type 'Rack'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'rack:' _name}}}
            <a href="/reparo/racks/{{_name}}">{{_name}}</a></td>
            <td nowrap><span class="label label-important">Rack</span></td>
            <td><a href="/reparo/assets/{{_name}}"><i class="icon-list"></i> Assets</a></td>
            <td></td>
            <td></td>
            <td>{{rackprofile}}</td>
        {{/ifCond}}
        {{#ifCond _type 'Switch'}}
            <tr valign=top><td nowrap>
            <a href="/reparo/racks/networkdetails/{{rackid}}">{{_name}}</a></td>
            <td nowrap><span class="label label-important">Switch</span></td>
            <td><a href="/reparo/assets/{{rackid}}"><i class="icon-list"></i> Assets</a></td>
            <td><a href="/reparo/racks/{{rackid}}">{{rackid}}</a></td>
            <td></td>
            <td>{{rackprofile}}</td>
        {{/ifCond}}
        {{#ifCond _type 'Asset'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'asset:' _name}}}
            <a href="/reparo/assets/{{rackid}}/{{_name}}">{{_name}}</a>
            {{#ifNotEmpty fault}} 
                <a href="#" id="{{_name}}" rel="popover" data-placement="bottom" data-content="{{fault}}" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            {{/ifNotEmpty}}
            </td>
            <td nowrap><span class="label label-info">Asset</span></td>
            <td><a href="/reparo/assets/{{rackid}}">{{rackid}}</a></td>
            <td>{{servertype}}</td>
            <td>{{classOfService}}</td>
            <td>{{manufacturer}} /
                {{state}}</td>
        {{/ifCond}}
        {{#ifCond _type 'Server'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'server:' _name}}}
            <a href="/reparo/assets/{{rackid}}/{{assetid}}">{{_name}}</a></td>
            <td nowrap><span class="label label-info">Server</span></td>
            <td><a href="/reparo/assets/{{rackid}}/{{assetid}}">{{assetid}}</a></td>
            <td>{{ip}}</td>
            <td>{{classOfService}}</td>
            <td>{{servertype}} /
                {{osprofile}} /
                {{computetype}} /
                {{manufacturer}} /
                {{state}}</td>
        {{/ifCond}}
        {{#ifCond _type 'VM'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'vm:' _name}}}
            <a href="/reparo/assets/{{rackid}}/{{assetid}}">{{_name}}</a></td>
            <td nowrap><span class="label label-info">VM</span></td>
            <td><a href="/reparo/assets/{{rackid}}/{{assetid}}">{{assetid}}</a></td>
            <td>{{servertype}}</td>
            <td>{{classOfService}}</td>
            <td>{{type}} / 
                {{cpucount}} CPU</td>
        {{/ifCond}}
        {{#ifCond _type 'KVM'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'kvm:' _name}}}
            <a href="/reparo/assets/{{rackid}}/{{assetid}}">{{serverip}}</a></td>
            <td nowrap><span class="label label-info">KVM</span></td>
            <td><a href="/reparo/assets/{{rackid}}/{{assetid}}">{{assetid}}</a></td>
            <td>{{username}}</td>
            <td>{{classOfService}}</td>
            <td>{{novaservername}}</td>
        {{/ifCond}}
        {{#ifCond _type 'Function'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'func:' _name}}}
            <a href="/reparo/v3/{{_name}}">{{_name}}</a></td>
            <td nowrap><span class="label label-inverse">Function</span></td>
            <td>{{nugget}}</td>
            <td>{{alias}}</td>
            <td></td>
            <td>{{applicationid}}</td>
        {{/ifCond}}
        {{#ifCond _type 'V3'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'v3:' _name}}}
            <a href="/reparo/v3/{{function}}">{{_name}}</a></td>
            <td nowrap><span class="label">Compute</span></td>
            <td>{{function}}</td>
            <td>{{ipaddress}}</td>
            <td></td>
            <td>{{nugget}} /
                {{alias}}</td>
        {{/ifCond}}
        {{#ifCond _type 'Application'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'app:' _name}}}
            <a href="/reparo/applicationServices/details/{{appServiceId}}}">{{_name}}</a></td>
            <td nowrap><span class="label label-inverse">Application</span></td>
            <td>{{nugget}}</td>
            <td>{{environment}}</td>
            <td>{{classOfService}}</td>
            <td>{{architecture}}</td>
        {{/ifCond}}
        {{#ifCond _type 'Instance'}}
            <tr valign=top><td nowrap>
            {{{writeSaveBox 'inst:' _name}}}
            <a href="/reparo/serviceInstances/details/{{{instanceId}}}">{{_name}}</a></td>
            <td nowrap><span class="label">Instance</span></td>
            <td><a href="/reparo/applicationServices/details/{{{appServiceId}}}">{{app}}</td>
            <td>{{ip}}</td>
            <td>{{classOfService}}</td>
            <td>{{architecture}} /
                {{nugget}}</td>
        {{/ifCond}}
        </tr>
    {{/results}}
    </tbody></table>
  </script>
  <script type="text/javascript">
  SSLoad();
  </script>
