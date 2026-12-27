var REPAROCharts = function() {
	
	this.generatePercentPie = function(title, area, chartData, chartColors) {
        chart = new Highcharts.Chart({
            chart: {
                renderTo: area,
                spacingTop: 0,
                spacingBottom: 0,
                plotBackgroundColor: null,
                plotBorderWidth: null,
                plotShadow: false
            },
            credits: {
                enabled: false
              },
            title: { text: title },
            tooltip: {
                formatter: function() {
                    return '<b>'+ this.point.name +'</b>: '+ this.y;
                }
            },
            plotOptions: {
                pie: {
                    allowPointSelect: true,
                    cursor: 'pointer',
                    events : {
                    	click: function(event) {
                        }
                    },
                    dataLabels: {
                        enabled: true,
                        color: '#000000',
                        connectorColor: '#000000',
                        formatter: function() {
                            return '<b>'+ this.point.name +'</b>: '+ Highcharts.numberFormat(this.percentage, 2) +' %'
                        }
                    }

                }
            },
            colors: chartColors,
            series: [{
                type: 'pie',
                name: title,
                data: chartData
            }]
        });
    }

	this.generatePie = function(title, area, chartData, chartColors) {
        chart = new Highcharts.Chart({
            chart: {
                renderTo: area,
                spacingTop: 0,
                spacingBottom: 0,
                plotBackgroundColor: null,
                plotBorderWidth: null,
                plotShadow: false
            },
            credits: {
                enabled: false
              },
            title: { text: title },
            tooltip: {
                formatter: function() {
                    return '<b>'+ this.point.name +'</b>: '+ Highcharts.numberFormat(this.percentage, 0) +' %';
                }
            },
            plotOptions: {
                pie: {
                    allowPointSelect: true,
                    cursor: 'pointer',
                    events : {
                    	click: function(event) {
                        }
                    },
                    dataLabels: {
                        enabled: true,
                        color: '#000000',
                        connectorColor: '#000000',
                        formatter: function() {
                            return '<b>'+ this.point.name +'</b>: '+ this.y;
                        }
                    }
                }
            },
            colors: chartColors,
            series: [{
                type: 'pie',
                name: title,
                data: chartData
            }]
        });
    }

	this.generateIpmiStatus = function(chart, success, pwdfail, crdfail, timeout, senfail) {
        var pieData = [['Updated to latest',success], ['Failed [set password failed]',pwdfail], ['Failed [no credential]',crdfail], ['Failed [timeout]',timeout], ['Failed [no session]',senfail]];
        var chartColors = ['#66CC66', '#F89406', '#ff0000', '#0000cc', '#0010cc'];
        this.generatePercentPie('', chart, pieData, chartColors);
    }
	
	this.generateRackHealthStatus = function(chart, inuse, tf, maintain, warmcache, other) {
        var pieData = [['In Use',inuse], ['Warmcache',warmcache], ['In Maintenance',maintain], ['Pending Techrefresh',tf], ['Other',other]];
        var chartColors = ['#66CC66', '#F89406', '#ff0000', '#0000cc', 'grey'];
        this.generatePie('', chart, pieData, chartColors);
    }
	
	this.generateRackFaultDistribution = function(chart, cpu, memory, disk, mb, other) {
        var pieData = [['CPU',cpu], ['MEMORY',memory], ['Disk',disk], ['Mainboard',mb], ['Other',other]];
        var chartColors = ['#66CC66', '#F89406', '#ff0000', '#0000cc', 'grey'];
        this.generatePie('', chart, pieData, chartColors);
    }
	
	
	this.generateRackInfo = function(chart, slc, lvs, phx, lux, ams, syd) {
        var pieData = [['SLC',slc], ['LVS',lvs], ['PHX',phx], ['LUX',lux], ['AMS',ams], ['SYD',syd]];
        var chartColors = ['#66CC66', '#F89406', '#ff0000', '#0000cc'];
        this.generatePie('Rack Information', chart, pieData, chartColors);
    }

	this.generateCOSInfo = function(chart, prod, qa, sandbox, secure) {
        var pieData = [['Production',prod], ['QA',qa], ['Sandbox',sandbox], ['Secure',secure]];
        var chartColors = ['#99CC66', '#993366', '#CC9966', '#0000cc'];
        this.generatePie('Class Of Service Information', chart, pieData, chartColors);
    }
}
var REPAROCHART = new REPAROCharts();
