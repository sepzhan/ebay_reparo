<%@page import="net.sf.json.JSONArray"%>
<%@page import="java.io.*"%>
<%@page import="java.util.*"%>
<%@page import="java.text.*"%>
<%@page import="com.ebay.cloud.reparo.config.*"%>
<%@page import="com.ebay.cloud.reparo.timer.*"%>
<%@page
	import="com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring"%>
<%@page import="net.sf.json.JSONObject"%>
<%@include file="nav.jsp"%>

<div id="page">

	<h2>Scheduler Dashboard</h2>

	<div class="row-fluid" style="margin-left: -20px; margin-bottom: 20px">
		<div class="container-fluid content-box-main">
			<div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i> Number of Jobs
				</div>
				<div class="box-content" id="jobsmetricchat-numberOfJobs"
					style="height: 360px;"></div>
			</div>

			<div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i> Number of Running Jobs
				</div>
				<div class="box-content" id="jobsmetricchat-numberOfRunningJobs"
					style="height: 360px;"></div>
			</div>
		</div>
	</div>

	<div class="row-fluid" style="margin-left: -20px; margin-bottom: 20px">
		<div class="container-fluid content-box-main">
			<div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i> Number of Scheduled Jobs
				</div>
				<div class="box-content" id="jobsmetricchat-numberOfScheduledJobs"
					style="height: 360px;"></div>
			</div>

			<div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i> Jobs Distribution by Name
				</div>
				<div class="box-content" id="jobsmetricchat-jobsDistributionByName"
					style="height: 360px;"></div>
			</div>

		</div>
	</div>

	<div class="row-fluid" style="margin-left: -20px; margin-bottom: 20px">
		<div class="container-fluid content-box-main">

			<div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i> Average Schedule Time in Seconds
				</div>
				<div class="box-content"
					id="jobsmetricchat-averageScheduleTimeInSeconds"
					style="height: 360px;"></div>
			</div>

			<div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i> Max Schedule Time in Seconds
				</div>
				<div class="box-content"
					id="jobsmetricchat-maxScheduleTimeInSeconds" style="height: 360px;"></div>
			</div>
		</div>
	</div>

	<hr />

	<%
		String type = "Jobs";
		Boolean firstLine = true;
		Integer numOfCounters = 0;
		for (String name : RollingCounter.getAllCounterNames()) {
			if ((type != null) && !name.startsWith(type))
				continue;
			numOfCounters++;
		}

		if (numOfCounters == 0) {
			out.write("<span>No more content found. The content will be loaded in 5 minutes.</span>");
		} else {
			List<String> jobsCountNames = new ArrayList<String>();
			jobsCountNames.add("Jobs.NumberOfJobs");
			// jobsCountNames.add("Jobs.NumberOfScheduledJobs");
			jobsCountNames.add("Jobs.NumberOfRunningJobs");
			Chart jobsCountChat = new Chart("RunningJobsCount", "counter", jobsCountNames);
			jobsCountChat.generate(out);

			out.write("<br/ ><hr />");

			List<String> scheduledJobsCountNames = new ArrayList<String>();
			scheduledJobsCountNames.add("Jobs.NumberOfJobs");
			scheduledJobsCountNames.add("Jobs.NumberOfScheduledJobs");
			List<String> scheduledJobsCountColors = new ArrayList<String>();
			scheduledJobsCountColors.add("#7cb5ec");
			scheduledJobsCountColors.add("#434348");
			Chart jobsScheduleCountChat = new Chart("ScheduledJobsCount", "counter", scheduledJobsCountNames,
					scheduledJobsCountColors);
			jobsScheduleCountChat.generate(out);

			out.write("<br/ ><hr />");

			List<String> jobsDistributionByStatusNames = new ArrayList<String>();
			jobsDistributionByStatusNames.add("Jobs.NumberOfScheduledJobs");
			jobsDistributionByStatusNames.add("Jobs.NumberOfRunningJobs");
			List<String> jobsDistributionByStatusColors = new ArrayList<String>();
			jobsDistributionByStatusColors.add("#434348");
			jobsDistributionByStatusColors.add("#90ed7d");
			Chart jobsDistributionByStatusChat = new Chart("JobsFiredRate", "counter",
					jobsDistributionByStatusNames, jobsDistributionByStatusColors, true);
			jobsDistributionByStatusChat.generate(out);

			out.write("<br/ ><hr />");

			List<String> jobScheduleTimeNames = new ArrayList<String>();
			jobScheduleTimeNames.add("Jobs.MaxScheduleTimeInSeconds");
			jobScheduleTimeNames.add("Jobs.AverageScheduleTimeInSeconds");
			Chart scheduleTimeChat = new Chart("JobsScheduleTime", "counter", jobScheduleTimeNames,
					scheduledJobsCountColors);
			scheduleTimeChat.generate(out);
			
			out.write("<br/ ><hr />");

			List<String> jobRunningThreadCount = new ArrayList<String>();
			jobRunningThreadCount.add("Jobs.NumberOfRunningJobs");
			jobRunningThreadCount.add("Jobs.RunningThreadsCount");
			Chart jobRunningThreadChat = new Chart("RunningWorkerThreads", "counter", jobRunningThreadCount);
			jobRunningThreadChat.generate(out);
		}

		JSONObject instanceJobMetrics = LocalSchedulerMonitoring.getAllInstanceJobMetrics(null, false);
		JSONArray instanceJobSummaryArr = instanceJobMetrics.getJSONArray("instanceJobSummary");
		JSONObject jobsDistributionByName = instanceJobMetrics.getJSONObject("jobsDistributionByName");
		// out.write(instanceJobSummaryArr.toString());
	%>


	<script type="text/javascript">
		// Load
		loadJobsMetricChats();

		function loadJobsMetricChats() {
			var instanceJobSummaryArr =
	<%=instanceJobSummaryArr%>
		loadJobsMetricChat(instanceJobSummaryArr, "numberOfJobs", 0);
			loadJobsMetricChat(instanceJobSummaryArr, "numberOfRunningJobs", 0);
			loadJobsMetricChat(instanceJobSummaryArr, "numberOfScheduledJobs",
					0);

			var jobsDistributionByName =
	<%=jobsDistributionByName%>
		var jobsDistributionByNameArr = [];
			for ( var jobSimpleName in jobsDistributionByName) {
				var resoure = {};
				resoure["id"] = jobSimpleName;
				resoure["scheduler"] = {};
				resoure["scheduler"]["jobsDistributionByName"] = jobsDistributionByName[jobSimpleName];
				jobsDistributionByNameArr.push(resoure);
			}
			loadJobsMetricChat(jobsDistributionByNameArr,
					"jobsDistributionByName", 0);

			loadJobsMetricChat(instanceJobSummaryArr,
					"averageScheduleTimeInSeconds", 1);
			loadJobsMetricChat(instanceJobSummaryArr,
					"maxScheduleTimeInSeconds", 1);

		}

		function loadJobsMetricChat(instanceJobSummaryArr, field, type) {
			try {
				generateJobsMetricChat(type, 'jobsmetricchat-' + field,
						instanceJobSummaryArr, field, function(event) {
							console.log("host: "
									+ event.point.name.replace(/\s+/g, ""));
						});
			} catch (e) {
				console.log("err: " + e)
			}
		}

		function generateJobsMetricChat(type, chart, topResources, field,
				eventClickFn) {
			var topResourceArr = new Array();
			for ( var r in topResources) {
				var pair = {}
				try {
					pair["count"] = topResources[r]["scheduler"][field];
				} catch (e) {
					console.log("err: " + e)
					pair["count"] = -1;
				}
				var id = topResources[r]["id"];
				id = id.endsWith('ebay.com') ? id.substring(0, id.indexOf('.'))
						: id;
				pair["r"] = id;
				topResourceArr.push(pair);
			}

			var pieData = new Array();
			for (var i = 0; i < topResourceArr.length && i < 100; i++) {
				var resourceItem = new Array();
				resourceItem.push(topResourceArr[i].r);
				resourceItem.push(topResourceArr[i].count);
				pieData.push(resourceItem);
			}
			// var chartColors = [ '#66CC66', '#F89406', '#ff0000', '#0000cc' ];
			if (type == 1) {
				generateTimePie("seconds", '', chart, pieData, eventClickFn);
			} else {
				generateNumPie('', chart, pieData, eventClickFn);
			}

		}

		function generateNumPie(title, container, chartData, eventClickFn) {
			Highcharts
					.chart(
							container,
							{
								chart : {
									plotBackgroundColor : null,
									plotBorderWidth : null,
									plotShadow : false,
									type : 'pie'
								},
								title : {
									text : title
								},
								tooltip : {
									pointFormat : '<b>{point.percentage:.1f}%</b> ({point.y:,.0f})'
								},
								plotOptions : {
									pie : {
										allowPointSelect : true,
										cursor : 'pointer',
										dataLabels : {
											enabled : false,
											// color : '#000000',
											// connectorColor : '#000000',
											formatter : function() {
												return '<b>' + this.point.name
														+ '</b>: ' + this.y;
											}
										},
										events : {
											click : function(event) {
												eventClickFn(event);
											}
										},
										showInLegend : true
									}
								},
								legend : {
									enabled : true,
									layout : 'vertical',
									align : 'right',
									// width : 200,
									verticalAlign : 'top',
									useHTML : true,
									labelFormatter : function() {
										return '<div style="text-align: left; float:left;">'
												+ this.name
												+ ': '
												+ this.y
												+ '</div>';
									}
								},
								series : [ {
									// name : '',
									colorByPoint : true,
									data : chartData
								} ]
							});
		}

		function generateTimePie(timeUtil, title, container, chartData,
				eventClickFn) {
			Highcharts.chart(container, {
				chart : {
					plotBackgroundColor : null,
					plotBorderWidth : 0,
					plotShadow : false
				},
				title : {
					text : title,
					align : 'center'
				},
				tooltip : {
					pointFormat : '<b>{point.y:,.0f}</b> ' + timeUtil
				},
				plotOptions : {
					pie : {
						dataLabels : {
							enabled : false,
							// color : '#000000',
							// connectorColor : '#000000',
							formatter : function() {
								return '<b>' + this.point.name + '</b>: '
										+ this.y;
							}
						},
						startAngle : -90,
						endAngle : 90,
						center : [ '50%', '75%' ],

						allowPointSelect : true,
						cursor : 'pointer',
						events : {
							click : function(event) {
								eventClickFn(event);
							}
						},
						showInLegend : true
					}
				},
				legend : {
					enabled : true,
					layout : 'vertical',
					align : 'right',
					// width : 200,
					verticalAlign : 'top',
					useHTML : true,
					labelFormatter : function() {
						return '<div style="text-align: left; float:left;">'
								+ this.name + ': ' + this.y + '</div>';
					}
				},
				series : [ {
					type : 'pie',
					// name : '-',
					innerSize : '50%',
					data : chartData
				} ]
			});

		}
	</script>

</div>
<%@include file="footer.jsp"%>
