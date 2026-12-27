<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.db.mongo.data.CalendarSchedule" %>
<%@page import="java.text.SimpleDateFormat" %>


<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUHelper" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="net.sf.json.JSONObject" %>


<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<script src="/js/splitview/bootstrap.min.js"></script>

<%@include file="../../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="dctscalendar" />
</jsp:include>


<link rel="stylesheet" type="text/css" href="/calendar/examples/css/bootstrap.min.css">
<link rel="stylesheet" type="text/css" href="/calendar/examples/css/tui-time-picker.css">
<link rel="stylesheet" type="text/css" href="/calendar/examples/css/tui-date-picker.css">
<link rel="stylesheet" type="text/css" href="/calendar/dist/tui-calendar.css">
<link rel="stylesheet" type="text/css" href="/calendar/examples/css/default.css">
<link rel="stylesheet" type="text/css" href="/calendar/examples/css/icons.css">
    
<style>
.nav li+.nav-header {
	margin-top: 9px
}

.nav-list {
	padding-right: 15px;
	padding-left: 15px;
	margin-bottom: 0
}

.nav-list>li>a,
.nav-list .nav-header {
	margin-right: -15px;
	margin-left: -15px;
	text-shadow: 0 1px 0 rgba(255, 255, 255, 0.5)
}

.nav-list>li>a {
	padding: 3px 15px
}

.nav-list>.active>a,
.nav-list>.active>a:hover,
.nav-list>.active>a:focus {
	color: #fff;
	text-shadow: 0 -1px 0 rgba(0, 0, 0, 0.2);
	background-color: #08c
}

.nav-list [class^="icon-"],
.nav-list [class*=" icon-"] {
	margin-right: 2px
}

.nav-list .divider {
	*width: 100%;
	height: 1px;
	margin: 9px 1px;
	*margin: -5px 0 5px;
	overflow: hidden;
	background-color: #e5e5e5;
	border-bottom: 1px solid #fff
}
</style>
<%
String timezone= request.getParameter("timezone");
if(timezone==null){
	timezone="PST";
}
%>
<table border=1 width="100%">
	<tr  width="100%"><td colspan=1>
	    <font color='ED6F34' size='5'><b>&nbsp;&nbsp;DCTS Calendar </b></font>
	    <select id="timezone" style="width:120px; margin-top: 2px;margin-bottom: 8px;" onchange="refreshContent();">
	    	<option value="UTC-08:00" <%if(timezone!=null&&timezone.equalsIgnoreCase("PST")){%>selected<%}%>>PST</option>
	    	<option value="UTC-07:00" <%if(timezone!=null&&timezone.equalsIgnoreCase("MST")){%>selected<%}%>>MST</option>
	    	<option value="LOCAL" <%if(timezone!=null&&timezone.equalsIgnoreCase("LOCAL")){%>selected<%}%>>LOCAL</option>
	    	
	    </select>
	    &nbsp;&nbsp;<a target=_blank href="/reparo/lcmstatus/downloaddctscalendar?output=csv">Download</a>
    </td>
    </tr>
    <tr  width="100%" height="1780px" valign="top">
    
    <td width="100%">
    <div id="right" >
        <div id="menu">
            <span class="dropdown">
                <button id="dropdownMenu-calendarType" class="btn btn-default btn-sm dropdown-toggle" type="button" data-toggle="dropdown"
                    aria-haspopup="true" aria-expanded="true">
                    <i id="calendarTypeIcon" class="calendar-icon ic_view_month" style="margin-right: 4px;"></i>
                    <span id="calendarTypeName">Dropdown</span>&nbsp;
                    <i class="calendar-icon tui-full-calendar-dropdown-arrow"></i>
                </button>
                <ul class="dropdown-menu" role="menu" aria-labelledby="dropdownMenu-calendarType">
                    <li role="presentation">
                        <a class="dropdown-menu-title" role="menuitem" data-action="toggle-daily">
                            <i class="calendar-icon ic_view_day"></i>Daily
                        </a>
                    </li>
                    <li role="presentation">
                        <a class="dropdown-menu-title" role="menuitem" data-action="toggle-weekly">
                            <i class="calendar-icon ic_view_week"></i>Weekly
                        </a>
                    </li>
                    <li role="presentation">
                        <a class="dropdown-menu-title" role="menuitem" data-action="toggle-monthly">
                            <i class="calendar-icon ic_view_month"></i>Month
                        </a>
                    </li>
                    <li role="presentation">
                        <a class="dropdown-menu-title" role="menuitem" data-action="toggle-weeks2">
                            <i class="calendar-icon ic_view_week"></i>2 weeks
                        </a>
                    </li>
                    <li role="presentation">
                        <a class="dropdown-menu-title" role="menuitem" data-action="toggle-weeks3">
                            <i class="calendar-icon ic_view_week"></i>3 weeks
                        </a>
                    </li>
                    <li role="presentation" class="dropdown-divider"></li>
                    <li role="presentation">
                        <a role="menuitem" data-action="toggle-workweek">
                            <input type="checkbox" class="tui-full-calendar-checkbox-square" value="toggle-workweek" checked>
                            <span class="checkbox-title"></span>Show weekends
                        </a>
                    </li>
                    <li role="presentation">
                        <a role="menuitem" data-action="toggle-start-day-1">
                            <input type="checkbox" class="tui-full-calendar-checkbox-square" value="toggle-start-day-1">
                            <span class="checkbox-title"></span>Start Week on Monday
                        </a>
                    </li>
                    <li role="presentation">
                        <a role="menuitem" data-action="toggle-narrow-weekend">
                            <input type="checkbox" class="tui-full-calendar-checkbox-square" value="toggle-narrow-weekend">
                            <span class="checkbox-title"></span>Narrower than weekdays
                        </a>
                    </li>
                </ul>
            </span>
            <span id="menu-navi">
                <button type="button" class="btn btn-default btn-sm move-today" data-action="move-today">Today</button>
                <button type="button" class="btn btn-default btn-sm move-day" data-action="move-prev">
                    <i class="calendar-icon ic-arrow-line-left" data-action="move-prev"></i>
                </button>
                <button type="button" class="btn btn-default btn-sm move-day" data-action="move-next">
                    <i class="calendar-icon ic-arrow-line-right" data-action="move-next"></i>
                </button>
            </span>
            <span id="renderRange" class="render-range"></span>
        </div>
        <div id="calendar"></div>
        
    </div>
    </td>
    </tr>
    </table> 
    
    <!-- <script src="/calendar/examples/js/jquery-3.2.1.slim.min.js"></script> -->
    <script src="/calendar/examples/js/tui-code-snippet.min.js"></script>
    <script src="/calendar/examples/js/tui-time-picker.min.js"></script>
    <script src="/calendar/examples/js/tui-date-picker.min.js"></script>
    <script src="/calendar/examples/js/moment.min.js"></script>
    <script src="/calendar/examples/js/chance.min.js"></script>
    
	<script src="/calendar/dist/tui-calendar.js"></script>
	
	<script>
	function refreshContent() {
    	window.location.href = "/reparo/lcmstatus/dctscalendar?timezone="+$("#timezone option:selected").text();
    }
	
	function loadL1Assignees(WorkerList) {
		$.ajax({
			url : '/reparo/lcmstatus/l1autoticketassignees',
			processData : false,
			contentType : false,
			async: false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(data.result)
							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								
								var user_id = result[i]['user_id'];
								//alert(user_id);
								WorkerList.push(user_id);
							}
						} else {
							// console.log(status)
						}
					} catch (e) {
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
			}
		});
	}
	
	function loadSchedules(ScheduleList) {
		$.ajax({
			url : '/reparo/lcmstatus/dctscalendarschedules',
			processData : false,
			contentType : false,
			async: false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(data.result)
							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								var id = result[i]['id'];
				    			var calendarId = result[i]['calendarId'];
				        		var category = result[i]['category'];
				        		var state = result[i]['state'];
				        		var weight = result[i]['weight'];
				        		var start = result[i]['start'];
				        		var end = result[i]['end'];
				        		var title = result[i]['title'];
				        		var location = result[i]['location'];
				        		var color = result[i]['color'];
				        		var bgColor = result[i]['bgColor'];
				        		var dragBgColor = result[i]['dragBgColor'];
				        		var borderColor = result[i]['borderColor'];
				        		var isFocused = result[i]['isFocused'];
				        		var isPending = result[i]['isPending'];
				        		var isVisible = result[i]['isVisible'];
				        		var isAllDay = result[i]['isAllDay'];
				        		var isPrivate = result[i]['isPrivate'];
				        		var isReadOnly = result[i]['isReadOnly'];
				        		//alert(new Date(start).getDay());
				        		var selectedTimezone = $('#timezone option:selected').val();
				        		var startDay, endDay;
				        		const userTimezone = selectedTimezone === 'LOCAL'? Intl.DateTimeFormat().resolvedOptions().timeZone:selectedTimezone;
				        		startDay = moment(start).utcOffset(userTimezone).day();
				        		endDay = moment(end).utcOffset(userTimezone).day();
				        		let startLast = new Date(startDay).getDay();
				        		let endLast = new Date(endDay).getDay();
				        		if(startLast !== endLast){
				        		    isAllDay = "false";
				        		    category = "time";
				        		}                             
				        		var schedule = JSON.parse('{"id":"'+id+'","calendarId":"'+calendarId+'","title":"'+title+'","body":"","isAllDay":'+isAllDay+',"start":"'+start+'","end":"'+end+'","category":"'+category+'","dueDateClass":"","color":"'+color+'","bgColor":"'+bgColor+'","dragBgColor":"'+dragBgColor+'","borderColor":"'+borderColor+'","customStyle":"","isFocused":'+isFocused+',"isPending":'+isPending+',"isVisible":'+isVisible+',"isReadOnly":'+isReadOnly+',"isPrivate":'+isPrivate+',"goingDuration":0,"comingDuration":0,"recurrenceRule":"","location":"'+location+'","weight":"'+weight+'","state":"'+state+'","raw":{"class":"public"}}');

				        		ScheduleList.push(schedule);
				        		if(title=='alvin test'){
				        			//alert(JSON.stringify(schedule));
				        		}
				        		
				        		
							}
						} else {
							// console.log(status)
						}
					} catch (e) {
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
			}
		});
	}
    function generateWorkers(container,depth0,helper,helpers,partials,data,lookupProperty,alias1,alias2,alias3,alias4) {
    	WorkerList = [];
    	loadL1Assignees(WorkerList);
    	//alert(JSON.stringify(WorkerList));
    	var result="";
    	for(const value of WorkerList) {
    		result+=
    			("<li class=\""
    		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
    		    + "popup-section-item "
    		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
    		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
    		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
    		    + "icon "
    		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
    		    + "none\"></span>\n <span class=\""
    		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
    		    + "content\">"
    		    + value
    		    + "</span>\n </li>\n");
    		
    	}
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "L1 TEAM"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "L2 TEAM"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "L1 SLC TEAM"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "L1 RNO TEAM"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "L1 LVS TEAM"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "ALL TEAMS"
		    + "</span>\n </li>\n");
    	//alert(result);
    	return result;
        
    }   
    
    function generateWeights(container,depth0,helper,helpers,partials,data,lookupProperty,alias1,alias2,alias3,alias4) {
    	WorkerList = [];
    	loadL1Assignees(WorkerList);
    	//alert(JSON.stringify(WorkerList));
    	var result="";
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "0%"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "25%"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "50%"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "75%"
		    + "</span>\n </li>\n");
    	result+=
			("<li class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":27},"end":{"line":58,"column":41}}}) : helper)))
		    + "popup-section-item "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":58,"column":60},"end":{"line":58,"column":74}}}) : helper)))
		    + "dropdown-menu-item\">\n <span style=\"display:none\" class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":29},"end":{"line":59,"column":43}}}) : helper)))
		    + "icon "
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":59,"column":48},"end":{"line":59,"column":62}}}) : helper)))
		    + "none\"></span>\n <span class=\""
		    + alias4(((helper = (helper = lookupProperty(helpers,"CSS_PREFIX") || (depth0 != null ? lookupProperty(depth0,"CSS_PREFIX") : depth0)) != null ? helper : alias2),(typeof helper === alias3 ? helper.call(alias1,{"name":"CSS_PREFIX","hash":{},"data":data,"loc":{"start":{"line":60,"column":29},"end":{"line":60,"column":43}}}) : helper)))
		    + "content\">"
		    + "100%"
		    + "</span>\n </li>\n");
    	
    	//alert(result);
    	return result;
        
    }  
    </script>
    <script src="/calendar/examples/js/data/calendars.js"></script>
    <!-- <script src="/calendar/examples/js/data/schedules.js"></script> -->
    <script>
    function generateSchedule(viewName, renderStart, renderEnd) {
    	ScheduleList = [];
    	loadSchedules(ScheduleList);
        
    }
    
    function validateForm() {
    	if($('#user_id').val() == '') {
			alert('Please enter user id');
			return false;
		}
    	if($('#region').val() == '') {
			alert('Please select region for the user');
			return false;
		}
		return true;
	}
    
    function deleteAssignee(id){
		if(!confirm('Are you sure want to delete this member?')){
			return;
		}
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/deleteassignee",
            data: JSON.stringify({'id':id}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
            		var row = document.getElementById("tr_assignee_"+id);
            	    row.parentNode.removeChild(row);
                }else{
                	alert('delete failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
	}
    
    function saveAssigneeExcuse(id, value){
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/flipassigneestatus",
            data: JSON.stringify({'id':id,'status':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('flip enabled status failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
    	
    }
    
    //alert(JSON.stringify(ScheduleList));
    </script>
    <script src="/calendar/examples/js/app.js"></script>
    
 <br/>
 <b><hr style="border:1px solid black;" /></b>

 
 <font size=4 color='orange'>Members</font><br/><br/>
  <form method="POST" action="/reparo/lcmstatus/l1autoticketassignee/add" onsubmit="return validateForm();">      
  <table border=0 cellpadding=2 cellspacing=2 style="width:70%">

    <tr id="search1" valign=top>
    <td style="height:100%;vertical-align:middle" nowrap><b>User ID&nbsp;</b><input type="text"  name="user_id" value=""  style="width:100px;margin: 0;height: fit-content;" id="user_id"></td>
    
    
    <td style="height:100%;vertical-align:middle" nowrap><b>Weight&nbsp;</b><input type="text"  name="weight" value=""  style="width:50px;margin: 0;height: fit-content;" id="weight"></td>
    <td style="height:100%;vertical-align:middle" nowrap><b>Region&nbsp;</b>
    	<select id="region" name="region" style="width:100px;margin: 0;height: fit-content;">	
    		<option value="N/A">N/A</option>	
			<option value="SLC">SLC</option>
			<option value="LVS">LVS</option>
			<option value="RNO">RNO</option>
			<option value="SJC">SJC</option>		
		</select>
    </td>
    <td style="height:100%;vertical-align:middle" nowrap><b>Function&nbsp;</b>
    	<select id="function" name="function" style="width:100px;margin: 0;height: fit-content;">
    		<option value="N/A">N/A</option>	
			<option value="L1">L1</option>
			<option value="L2">L2</option>
			<option value="Hybrid">Hybrid</option>
			<option value="FTE">FTE</option>		
		</select>
    </td>
	
	<td style="height:100%;vertical-align:middle" align="right" colspan="8" width="5%"><input type="submit" onsubmit="return validateForm();" value="Add/Update"></td>
    </tr>
  </table>
  </form>       

<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");


if(it!=null && it.getResult()!=null){ %>
<hr>
	<table id="sTable" class="tablesorter table table-striped table-condensed" border=0 style="width:70%">
			<tbody style="display:block;height:600px;overflow-y:auto;overflow-x:hidden;">
			<tr>
				<th style="width:18%;">User ID</th><th style="width:12%;">Weight</th><th style="width:15%;">Region</th><th style="width:15%;">Function</th><th style="width:5%;">Enabled</th><th style="width:5%;">Delete</th>
	    	</tr>
	        
		    <%	    
		    	for (Entity search : it.getResult().getResult()) {
	    		if(search!=null && StringUtils.equals("rule", search.get("type"))){
		       		continue;
		       	}
		        pageContext.setAttribute("entity", search);
		    %>
	        <tr valign=top id="tr_assignee_<%=search.get("user_id")%>">	        
	        <td style="width:18%"><%=search.get("user_id")%></td>
	        <td style="width:12%"><%=search.get("weight")+""%></td>
	        <td style="width:15%"><%=search.get("region")%></td>
	        <td style="width:15%"><%=search.get("function")==null?"N/A":search.get("function")%></td>
	        <td style="width:5%"><input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveAssigneeExcuse('<%=search.get("user_id")%>',this.checked);" <%="1".equalsIgnoreCase(search.get("enabled"))?"checked":""%>/></td>        
	        <td style="width:5%"><img src="/img/<%=PaasContext.getBuildId()%>/delete.png" onclick="deleteAssignee('<%=search.get("user_id")%>');" /></td>
	             
	             
	        </tr>
	    <%}%>
	</tbody></table>
<%}%>

<%@include file="../../apifooter.jsp"%>
