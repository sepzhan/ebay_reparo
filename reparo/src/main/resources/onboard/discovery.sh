
# Initializes the environment for processing
init(){
VERSION=0.1
#OLD_PATH=`echo $PATH`
PATH=$PATH:/sbin:/usr/sbin
DATE=`date '+%Y.%m.%d.%H.%M.%S'`
TEMP="/tmp"
SYSINFODIR="$TEMP/discovery.$DATE"
#SYSINFONEWDIR="$TEMP/discovery.$DATE"
ERRLOG="${SYSINFODIR}/sysinfo_err.log"
FACTSYAML="${SYSINFODIR}/facts.yaml"
PAYLOAD="${SYSINFODIR}/register-asset-payload"
mkdir "$SYSINFODIR"
echo "Script results at $ERRLOG"
cat $ERRLOG
echo "Facts at:  $FACTSYAML"
#TODO: rpunati. Set the OS and change the command strings based on that.
}

# Destructor to cleanup any temporary files.
cleanup(){
echo "Enter Cleanup...."
#rm -fr  "$SYSINFODIR"
echo "Exit Cleanup...."
}

#Retrieves all the bios information
biosinfo(){
COMMAND_SUPPORT=1
ROOT_PERM=1
type dmidecode > /dev/null 2>&1
if [ "$?" != "0" ]
then
$COMMAND_SUPPORT=0
echo  "ERROR : BIOSINFO: Bios information is not available."
else
dmidecode > /dev/null 2>&1
if [ "$?" != "0" ]
then
ROOT_PERM=0
echo  "ERROR : BIOSINFO: Run the script with root priviledge."
fi
fi

if test $COMMAND_SUPPORT -eq 1  -a  $ROOT_PERM -eq 1
then
echo  "     ***********************************************"
echo  "     ==::BIOS  CONFIGURATION INFORMATION       ::== "
echo  "     ***********************************************"

echo "bios_vendor: "`dmidecode -s bios-vendor|tr -d ' '`
echo "bios_version: "`dmidecode -s bios-version|tr -d ' '`
echo "bios_release_date: "`dmidecode -s bios-release-date|tr -d ' '`
echo "manufacturer: \""`dmidecode -s system-manufacturer|tr -d ' '`"\""
echo "productname: \""`dmidecode -s system-product-name|tr -d ' '`"\""
#echo "systemversion: \""`dmidecode -s system-version|tr -d ' '`"\""
echo "asset_uuid: "`dmidecode -s system-uuid|tr -d ' '`
echo "serialnumber: \""`dmidecode -s system-serial-number|tr -d ' '`"\""
echo "asset_tag: "`dmidecode -s chassis-asset-tag|tr -d ' '`
echo "physicalprocessorcount: \""`dmidecode -s processor-frequency |wc -l|tr -d ' '`"\""
echo "processor_frequency: \""`dmidecode -s processor-frequency | sort -u|tr -d ' '`"\""
echo "processorcount: \""`cat /proc/cpuinfo | grep -i processor |wc -l|tr -d ' '`"\""
echo "type: \""`dmidecode -s chassis-type|tr -d ' '`"\""
echo "boardmanufacturer: "`facter|grep 'boardmanufacturer'|awk -F"=>" '{print $2}'|tr -d ' '`
echo "boardproductname: "`facter|grep 'boardproductname'|awk -F"=>" '{print $2}'|tr -d ' '`
echo "boardserialnumber: "`facter|grep serial|awk -F"=>" '{print $2}'|tr -d ' '`
#echo `dmidecode -t processor | sed '/Core Count/!d; s/Core Count:/core_count:\"/'| sort -u|tr -d ' '`"\""
echo "core_count: "`dmidecode -t processor |grep -i "core count" | uniq |awk -F: '{print $2}'|tr -d ' '`
fi
}

processorinfo(){
COMMAND_SUPPORT=1
if [ ! -r /proc/cpuinfo ]
then
COMMAND_SUPPORT=0
echo "ERROR : PROCESSORINFO: Processor information is not available."
fi
#TODO: rpunati. The following command is pulling out all the relevan information on the processor.
# The exisiting yaml is only making use one or two things. This information is helpful in the building
# the complete picture of the hardware. Hence it is not filtered.
if test $COMMAND_SUPPORT -eq 1
then
echo  "     ***********************************************"
echo  "     ==::PROCESSORS  CONFIGURATION INFORMATION     ::== "
echo  "     ***********************************************"
#cat /proc/cpuinfo | awk -F\: '{if ( $1 ~ "processor" ) {pin=$2; sub(/[ \t]+|[ \t]+/,"",pin);} lhs=$1; gsub(/^[ \t]+|[ \t]+/,"_",lhs);  sub(/^[ \t]+/,"",$2); printf "%s%s:\"%s\"\n", lhs,pin, $2 }' | sed '/processor\|vendor\|model\|cpu/!d;s/_//g'

INITCOUNT=0
step=0
cat /proc/cpuinfo | grep "model name\|cpu MHz" | while read -r line;do 
	if [ $step -eq 2 ]
	then (( INITCOUNT++ ))
		step=0
	fi
	if [[ $line == *model* ]]
	then
	echo "processor$INITCOUNT: "`echo $line | awk -F: '{print $2}'|tr -d ' '`; 
	fi
	if [[ $line == *MHz* ]]
	then
	echo "processor${INITCOUNT}_frequency: \"`echo $line | awk -F: '{print $2}'|tr -d ' '`\"" ;
	fi
	(( step++ )) 
	 done
echo "physicalprocessorcount: `cat /proc/cpuinfo |grep 'physical id' | sort | uniq | wc -l|tr -d ' '`"
echo "processorcount: "`cat /proc/cpuinfo |grep "processor"|wc -l|tr -d ' '`
fi
}

# Memory information routine.
memoryinfo(){
COMMAND_SUPPORT=1
if [ ! -r /proc/meminfo ]
then
COMMAND_SUPPORT=0
echo  "ERROR : MEMORYINFO: Memory information is not available."
fi

if test $COMMAND_SUPPORT -eq 1
then
echo  "     ***********************************************"
echo  "     ==::MEMORY  CONFIGURATION INFORMATION     ::== "
echo  "     ***********************************************"
divf=`echo $((1024 * 1024))`
memtotal=`cat /proc/meminfo | grep MemTotal|awk -F: '{print $2}'`;memt=`echo $memtotal|awk '{print $1}'`;echo "memorytotal: "`expr $(($memt/$divf))` GB
memfree=`cat /proc/meminfo | grep MemFree|awk -F: '{print $2}'`;memt=`echo $memfree|awk '{print $1}'`;echo "memoryfree: "`expr $(($memt/$divf))` GB

swapfree=`cat /proc/meminfo | grep SwapCached|awk -F: '{print $2}'`;swapt=`echo $swapfree|awk '{print $1}'`;echo "swapsize: "`expr $(($swapt/$divf))` GB
#cat /proc/meminfo | grep -i "Mem[Total,Free]"  | sed 's/MemTotal/memorytotal/;s/MemFree/memoryfree/' | sed 's/: */: "/;s/$/"/'
#cat /proc/meminfo | grep -i "Mem[Total]"  | sed 's/MemTotal/memorysize/' | sed 's/: */: "/;s/$/"/'
#cat /proc/meminfo | grep -i "Swap[Total,Free]" | sed 's/SwapTotal/swapsize/;s/SwapFree/swapfree/' | sed 's/: */: "/;s/$/"/'
fi
}

#Tara - lsblk working on  Cassini - ubuntu - not working on ESX machines
###
diskinfo() {
COMMAND_SUPPORT=1
ROOT_PERM=1
type lsblk > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo "ERROR : DISKINFO: Disk information is not available with lsblk."
COMMAND_SUPPORT=0
else
lsblk > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo  "ERROR : DISKINFO: Run the script with root priviledge."
ROOT_PERM=0
fi
fi

if test $COMMAND_SUPPORT -eq 1  -a  $ROOT_PERM -eq 1
then
echo  "     ***********************************************"
echo  "     ==::DISK  CONFIGURATION INFORMATION       ::== "
echo  "     ***********************************************"
BLOCKDISKS=`lsblk -io KNAME,TYPE,SIZE,MODEL | sed '/SAN/d;/disk/!d' | awk '{print "/dev/"$1}'`
COUNTER=1
for disk in $BLOCKDISKS
do
echo "disk${COUNTER}_device: "$disk
# change size into bytes
#echo "disk${COUNTER}_size: "`lsblk -io TYPE,SIZE $disk | sed '/disk/!d' |awk '{print $2}'`
echo "disk${COUNTER}_size: "`df|grep $disk|awk '{print $2}'|tr -d ' '`
echo "disk${COUNTER}_model: "`lsblk -io TYPE,MODEL $disk | sed '/disk/!d' |awk '{print $2}'|tr -d ' '`

#echo "disk${COUNTER}_serial:\"`lshw -class $disk | grep serial | awk '{print $2}'`\""
echo "disk${COUNTER}_serial: `lshw -class disk | grep 'logical name\|serial' | grep -A1 $disk |grep serial| awk -F: '{print $2}'|tr -d ' '`"
# TODO: check if smartctl works on other machines
#echo "disk${COUNTER}_id: wwn-`smartctl -i $disk | grep "Logical Unit id" | awk -F[:] '{print $2}' | sed 's/ //g'`"
echo "disk${COUNTER}_id: wwn-`smartctl -i $disk | grep "LU WWN Device Id" | awk -F: '{print $2}' | tr -d ' '`"
echo "disk${COUNTER}_firmware: \"`lshw -class disk | grep 'logical name\|version' | grep -A1 $disk | grep version | awk '{print $2}'|tr -d ' '`\""
#Vendor not available for most
#TODO: find disk health
#echo "disk${COUNTER}_vendor: `lshw -class $disk | grep 'logical name\|version' | grep -A1 $disk | grep version | awk '{print $2}'`"
(( COUNTER++ ))
done
(( COUNTER--))
#echo "disks_count: "`df | grep "/dev/" | wc -l`
echo "disks_count: $COUNTER"
fi

}



# System configuration information
configinfo(){
COMMAND_SUPPORT=1
ROOT_PERM=1
type uname > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo "ERROR : CONFIGINFO: Config information is not available."
COMMAND_SUPPORT=0
else
uname > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo  "ERROR : CONFIGINFO: Run the script with root priviledge."
ROOT_PERM=0
fi
fi

if test $COMMAND_SUPPORT -eq 1  -a  $ROOT_PERM -eq 1
then
echo  "     ***********************************************"
echo  "     ==::BASIC SYSTEM CONFIGURATION INFORMATION::== "
echo  "     ***********************************************"
#echo  "kernel: "`uname -s`""
echo "kernel: "`facter |grep -m1 kernel | awk -F"=>" '{print $2}'|tr -d ' '`
#echo  "kernelmajversion: \""`uname -r | grep -o -E "[0-9]{1,3}\.[0-9]{1,3}"`"\""
echo "kernelmajversion: "`facter |grep kernelmajversion | awk -F"=>" '{print $2}'|tr -d ' '`
#echo  "kernelversion: \""`uname -r | awk -F \- '{ print $1}'|tr -d ' '`"\""
echo "kernelversion: "`facter |grep kernelversion | awk -F"=>" '{print $2}'|tr -d ' '`
echo  "kernelrelease: "`facter |grep kernelrelease | awk -F"=>" '{print $2}'|tr -d ' '`
echo  "hardwaremodel: \"`facter |grep hardwaremodel | awk -F"=>" '{print $2}'|tr -d ' '`\""
echo  "hardwareisa: \"`facter |grep hardwareisa | awk -F"=>" '{print $2}'|tr -d ' '`\""
echo  "architecture: `facter |grep architecture | awk -F"=>" '{print $2}'|tr -d ' '`"
echo  "hostname: \"`facter |grep hostname | awk -F"=>" '{print $2}'|tr -d ' '`\""
echo  "fqdn: `hostname -f|tr -d ' '`"
echo "domain: "`facter|grep domain|awk -F"=>" '{print $2}'|tr -d ' '`
echo "operatingsystemrelease: \"`facter |grep "operatingsystemrelease =>" | awk -F"=> " '{print $2}'|tr -d ' '`\""
echo "operatingsystem: \"`facter |grep "operatingsystem =>" | awk -F"=> " '{print $2}'|tr -d ' '`\""
echo  "osfamily: \""`facter |grep "osfamily =>" | awk -F"=> " '{print $2}'|tr -d ' '`"\""
echo "id: \"`id | sed 's/(/ /g;s/)/ /g' | awk '{print $2}'|tr -d ' '`\""
echo "timezone: \"`date | awk '{print $5}'|tr -d ' '`\""
echo "ps: \"ps -ef\""
echo "path: \""$PATH"\""
fi
}



#TODO:rpunati This need to pull out more information like Raid versions
#Disk information lshw -class disk or lsblk -a



#Tara - used Tod's
#DNS information
dnsinfo(){
COMMAND_SUPPORT=1
ROOT_PERM=1
if [ ! -f "/etc/resolv.conf" ]
then
echo  "ERROR : DNSINFO: DNS information is not available."
COMMAND_SUPPORT=0
fi

if test $COMMAND_SUPPORT -eq 1
then
echo  "     ***********************************************"
echo  "     ==::DNS 	CONFIGURATION 	   INFORMATION::== "
echo  "     ***********************************************"
#head -1 /etc/resolv.conf | sed 's/ /:"/;s/$/"/'
#  Tara - command enough till awk....no need of head and sed
echo "primarydns: "`cat /etc/resolv.conf | grep nameserver | awk '{print $2}' | head -1|tr -d ' '`
echo "secondarydns: "`cat /etc/resolv.conf | grep nameserver | awk '{print $2}' | head -2| tail -1|tr -d ' '`
fi
}

# Network information
networkinfo(){
COMMAND_SUPPORT=1
ROOT_PERM=1
type ifconfig > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo  "ERROR : NETWORKINFO: Network information is not available."
COMMAND_SUPPORT=0
else
ifconfig > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo "ERROR : NETWORKINFO: Run the script with root priviledge."
ROOT_PERM=0
fi
fi

if test $COMMAND_SUPPORT -eq 1  -a  $ROOT_PERM -eq 1
then
echo  "     ***********************************************"
echo  "     ==::NETWORK  CONFIGURATION INFORMATION       ::== "
echo  "     ***********************************************"
#ifconfig -a | sed '/HWaddr/!d' | awk '{ print "macaddress_"$1":" "\"" $5 "\""}'
#ifconfig -s | sed '/eth\|br\|vnet\|lo/!d' | awk '{print "mtu_"$1 ":" $2}'
#ifconfig -a | sed  '/eth\|br\|vnet\|inet\|lo/!d' | sed -n '1{h;n};/inet/{s// /;H;n};{x;s/\n//g;p};${x;p}' | awk '{ if ($1 == "lo") print "ipaddress_"$1":" "\"" $5 "\""; else print "ipaddress_"$1":" "\"" $6 "\""}' | sed 's/addr://'
#ifconfig -a | sed  '/eth\|br\|vnet\|inet\|lo/!d' | sed -n '1{h;n};/inet/{s// /;H;n};{x;s/\n//g;p};${x;p}' | awk '{ if ($1 == "lo") print "network_"$1":" "\"" $5 "\""; else print "network_"$1":" "\"" $6 "\""}' | sed 's/addr://'
#ifconfig -a | sed  '/eth\|br\|vnet\|inet\|lo/!d' | sed -n '1{h;n};/inet/{s// /;H;n};{x;s/\n//g;p};${x;p}' | awk '{ if ($1 == "lo") print "netmask_"$1":" "\"" $6 "\""; else print "netmask_"$1":" "\"" $8 "\""}' | sed 's/Mask://'


for i in `ifconfig -a|grep -o 'eth[0-9]\|br[0-9]\|lo\|vnet'`; do
	ipaddress=""
	echo "ipaddress_${i}: \"`ifconfig -a $i|grep -o 'inet addr: *[0-9.]*'|awk -F: '{print $2}'|tr -d ' '`\""
	echo "netmask_${i}: \"`ifconfig -a $i|grep -o 'Mask: *[0-9.]*'|awk -F: '{print $2}'|tr -d ' '`\""
	ipaddress=`ifconfig -a $i|grep -o 'inet addr: *[0-9.]*'|awk -F: '{print $2}'|tr -d ' '`
	netmask=`ifconfig -a $i|grep -o 'Mask: *[0-9.]*'|awk -F: '{print $2}'|tr -d ' '`
	#echo "network_inet6${i}: \"`ifconfig -a $i|grep -o 'Mask: *[0-9.]*'|awk -F: '{print $2}'|tr -d ' '`\""
	if [ -n "$ipaddress" ] && [ -n $netmask ]
	then
	IFS=. read -r i1 i2 i3 i4 <<< "$ipaddress"
	IFS=. read -r m1 m2 m3 m4 <<< "$netmask"
	printf "network_%s: %d.%d.%d.%d\n" "$i" "$((i1 & m1))" "$(($i2 & m2))" "$((i3 & m3))" "$((i4 & m4))"
	fi
	ipaddress=""
	netmask=""
done


echo "default_gateway: "`netstat -nr | awk '{if ($1 == "0.0.0.0" || $1 == "default") print $2; }'|tr -d ' '`
fi
}

#NIC information
nicinfo(){
COMMAND_SUPPORT=1
ROOT_PERM=1
type ethtool > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo  "ERROR : NICINFO: Nic information is not available."
COMMAND_SUPPORT=0
else
ethtool --version  > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo "ERROR : NICINFO: Run the script with root priviledge."
ROOT_PERM=0
fi
fi

if test $COMMAND_SUPPORT -eq 1  -a  $ROOT_PERM -eq 1
then
echo  "     ***********************************************"
echo  "     ==::NIC 	CONFIGURATION 	   INFORMATION::== "
echo  "     ***********************************************"/
#BOOTMAC=`cat /proc/cmdline | awk '{print $4}'| sed 's/BOOTIF=01-//;s/-/:/g;s/ //g'`
#BOOTMACINDEX=`cat /proc/cmdline | awk '{print $4}'| sed 's/BOOTIF=//'|awk -F - '{print $1}'`


# Shell variables need to be expanded hence the double quotes are used in the sed constructs.
echo "interfaces: \""`ifconfig -a| grep '^[a-z0-9]' | awk '{printf $1 "," }' | sed 's/" /"/;s/,$//g'|tr -d ' ' `"\""
#INTERFACES=`cat /etc/network/interfaces | grep inet  | grep eth | awk '{print $2}'`
INTERFACES=`ls /etc/sysconfig/network-scripts | grep '^ifcfg-eth*' | awk -F"-" '{print $2}'|tr -d ' '`
COUNTER=1
for iface in $INTERFACES
do
	echo "nic${COUNTER}_device: "$iface
	#ethtool  -i $iface | sed "/^version:/!d;s/: /:\"/;s/$/\"/;s/version/nic${COUNTER}_version/"
	echo "nic${COUNTER}_version: \"`ethtool -i $iface| grep "firmware-version"|awk -F: '{print $2}'|tr -d ' '`\""
	#ethtool  -i $iface | sed "/^bus-info:/!d;s/: /:\"/;s/$/\"/;s/bus-info/nic${COUNTER}_pcislot/"
	echo "nic${COUNTER}_pcislot: \"`ethtool -i $iface| grep bus-info|awk -F": " '{print $2}'|tr -d ' '`\""
	#ethtool  $iface | sed "/Link/!d;s/\t//;s/: /:\"/;s/$/\"/;s/Link detected/nic${COUNTER}_link/"
	echo "nic${COUNTER}_link: \"`ethtool $iface| grep "Link detected"|awk -F: '{print $2}'| tr -d ' '`\""
	echo "nic${COUNTER}_speed: \"`ethtool $iface| grep "Speed:"|awk -F: '{if ( $2 ~ "Unknown!" ) print "unknown"; else print $2}'|tr -d ' '`\""
	#ethtool  $iface | sed "/Speed/!d;s/\t//;s/: /:\"/;s/$/\"/;s/Speed/nic${COUNTER}_speed/"
	#MACADDR=`ethtool  -P $iface | awk '{print $3}'|sed "s/ //g"`
	MACADDR=`ifconfig -a $iface | grep -o 'HWaddr [0-9A-Z:]*'|awk -F" " '{print $2}'`
	echo "nic${COUNTER}_macaddress: \""$MACADDR"\""
	#ethtool  -P $iface | sed "s/Permanent address/nic${counter}_macaddress/;s/: /:\"/;s/$/\"/"
	IPADDR=`ifconfig $iface | grep 'inet addr:' | cut -d: -f2 | awk '{ print $1}'`
	echo "nic${COUNTER}_ipaddress: "$IPADDR
	#" `ifconfig $iface | grep 'inet addr:' | cut -d: -f2 | awk '{ print $1}'`"\""
	NETMASK=`ifconfig -a $iface|grep -o 'Mask: *[0-9.]*'|awk -F: '{print $2}'`
	echo "nic${COUNTER}_netmask: "$NETMASK
	#echo "nic${COUNTER}_netmask:\"" `ifconfig $iface | grep 'inet addr:' | cut -d: -f4 | awk '{ print $1}'`"\""
	
	
	#if test -n "$BOOTMAC" -a "$MACADDR" == "$BOOTMAC" -a $COUNTER -eq $BOOTMACINDEX
	ONBOOT=`cat /etc/sysconfig/network-scripts/ifcfg-$iface | grep "ONBOOT"`
	if [[ $ONBOOT == *yes* ]]
	then
		echo "nic${COUNTER}_bootif: \"yes\""
		echo "ipaddress: \""$IPADDR"\""
		echo "macaddress: \""$MACADDR"\""
		echo "netmask: \""$NETMASK"\""
	fi
	(( COUNTER++ ))
done

(( COUNTER-- ))
echo "nic_count: "$COUNTER

fi
}
# System uptime information
uptimeinfo(){
COMMAND_SUPPORT=1
ROOT_PERM=1
type dmidecode > /dev/null 2>&1
type uptime > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo  "ERROR : UPTIMEINFO: Uptime information is not available."
COMMAND_SUPPORT=0
else
uptime  > /dev/null 2>&1
if [ "$?" != "0" ]
then
echo "ERROR : UPTIMEINFO: Run the script with root priviledge."
ROOT_PERM=0
fi
fi
if test $COMMAND_SUPPORT -eq 1  -a  $ROOT_PERM -eq 1
then
echo "uptime: \"`uptime | awk '{print $3}'|tr -d ' '`\""
echo "uptime_days: "`uptime | awk '{print $3}'|tr -d ' '`
echo "uptime_hours: "`uptime | awk '{print $1}' | awk -F: '{print $1}'|tr -d ' '`
echo "uptime_minutes: "`uptime | awk '{print $1}' | awk -F: '{print $2}'|tr -d ' '`
echo "uptime_seconds: "`uptime | awk '{print $1}' | awk -F: '{print $3}'|tr -d ' '`
fi
}

# Retrieve all BMC details
#TODO:rpunati. Find a way to rettrieve this information.
bmcinfo(){
echo "bmc_ipsource: "`ipmitool lan print | grep -i "Source" | awk -F: '{print $2}' |tr -d ' '`
echo "bmc_ipaddress: "`ipmitool lan print | grep -i "IP Address" |grep -v "Source" |awk -F: '{print $2}' |tr -d ' '`
echo "bmc_macaddress: "`ipmitool lan print | grep -i "MAC Address"| awk -F": " '{print $2}'|tr -d ' '`
echo "bmc_netmask: "`ipmitool lan print | grep -i "Subnet Mask" | awk -F: '{print $2}' | tr -d ' '`
echo "bmc_version: "`ipmitool mc info | grep -i "Firmware Revision" | awk -F: '{print $2}' |tr -d ' '`
}


# Setting Linux Stadard distribution variables.
#TODO: rpunati. Find out and fill these values in.
lsbdistinfo(){

#if [ "Ubuntu" =~ `uname -a` ]
#then
#COMMAND="cat /etc/lsb-release"
#echo "lsbdistcodename:\"`$COMMAND | grep DISTRIB_CODENAME | awk -F= '{print $2}'`\""
#echo "lsbdistdescription:\"`$COMMAND | grep DISTRIB_DESCRIPTION | awk -F= '{print $2}'`\""
#echo "lsbdistid:\"`$COMMAND | grep DISTRIB_ID | awk -F= '{print $2}'`\""
#echo "lsbdistrelease:\"`$COMMAND | grep DISTRIB_RELEASE | awk -F= '{print $2}'`\""
#echo "lsbmajdistrelease:\"`$COMMAND | grep DISTRIB_RELEASE | awk -F= '{print $2}'`\""
#else
#COMMAND="/usr/bin/lsb_release -a"
#echo "lsbdistcodename:\"`$COMMAND | grep Codename | awk -F: '{print $2}'`\""
#echo "lsbdistdescription:\"`$COMMAND | grep Description | awk -F: '{print $2}'`\""
#echo "lsbdistid:\"`$COMMAND | grep "Distributor ID" | awk -F: '{print $2}'`\""
#echo "lsbdistrelease:\"`$COMMAND | grep Release | awk -F: '{print $2}'`\""
#echo "lsbmajdistrelease:\"`$COMMAND | grep Release | awk -F: '{print $2}'`\""
#fi

echo "lsbdistcodename: \"`facter | grep lsbdistcodename| awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "lsbdistdescription: \"`facter | grep lsbdistdescription| awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "lsbdistid: \"`facter | grep lsbdistid| awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "lsbdistrelease: \"`facter | grep lsbdistrelease| awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "lsbmajdistrelease: \"`facter | grep lsbdistrelease| awk -F"=>" '{print $2}'|tr -d ' '`\""


}

# Setting all the variables to keep fully backward compatible. These need to be deprecated.
miscinfo(){
echo "facterversion: `facter -v`"
echo "rubyversion: \"`facter |grep -i "rubyversion" |awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "rubysitedir: \"`facter |grep -i "rubysitedir" |awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "puppetversion: \"`facter |grep -i "puppetversion" |awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "lib: \"/var/www/minios/local/facter/\""
}

#TODO: This function need to removed by making these values at the right place.
unknowninfo(){
#if [ `apt-cache policy selinux |grep Installed |grep none |wc -l` -eq 1]
#then selnxdisable="false"
#else
#echo "Need to find out how selinux status can be check"
#selnxdisable="true"
#echo "selinux:\"$selnxdisable\""
echo "selinux: \"`facter |grep selinux | awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "is_virtual: \"`facter |grep -i "is_virtual" |awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "virtual: \"`facter |grep -E "^virtual" |awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "uniqueid: \"`facter |grep -i "uniqueid" |awk -F"=>" '{print $2}'|tr -d ' '`\""
echo "augeasversion: \"`facter |grep -i "augeasversion" |awk -F"=>" '{print $2}'|tr -d ' '`\""
#fi
}

xformtoyaml(){
echo  "---" >> $FACTSYAML
cat $ERRLOG | sed '/\*\*/d;/==/d' >> $FACTSYAML
echo "<registerAssetRequest><assetInfo>" >> $PAYLOAD
echo  "---" >> $PAYLOAD
cat $ERRLOG | sed '/\*\*/d;/==/d' >> $PAYLOAD
echo "</assetInfo></registerAssetRequest>" >> $PAYLOAD
}

upload(){
LOGHOST=http://installsvc.vip
SERIAL=`facter serialnumber`
DATETIME=`date --rfc-3339=seconds|cut -c 1-16|tr ' :' '--'`
UPLOADDIR="$LOGHOST/logs/minios-$SERIAL/"
	echo "Creating $UPLOADDIR for my logs..."
	curl -X MKCOL $UPLOADDIR
	UPLOADDIR="$LOGHOST/logs/minios-$SERIAL/$DATETIME/"

echo "Creating $UPLOADDIR for my logs..."
curl -X MKCOL $UPLOADDIR
echo "Uploading logs to $UPLOADDIR..."
curl --upload-file $PAYLOAD $UPLOADDIR
curl --upload-file $FACTSYAML $UPLOADDIR
}
main(){
#TODO: rpunati Only stdout is redirected. Stderr may need to be captured.
echo "Entering Main module....."
export PATH=$PATH:/usr/sbin:/sbin
biosinfo >> $ERRLOG
configinfo >> $ERRLOG
processorinfo >> $ERRLOG
memoryinfo >> $ERRLOG
diskinfo >> $ERRLOG
dnsinfo >> $ERRLOG
networkinfo >> $ERRLOG
nicinfo >> $ERRLOG
uptimeinfo >> $ERRLOG
bmcinfo >> $ERRLOG
lsbdistinfo >> $ERRLOG
miscinfo >> $ERRLOG
unknowninfo >> $ERRLOG
xformtoyaml
upload
echo "Exiting Main module....."
}


######################################################################################################################
##############********************   EXECUTION OF THE SCRIPT STARTS HERE   ********************#######################
######################################################################################################################

#Step 1 :-
# Initialize the environment
trap "cleanup $1 ; " 1 2 3 7 9 11 15
init "$@"

# Step 2 :-
# Calling the main function
trap "cleanup $1 ; " 1 2 3 7 9 11 15
main "$@"

# Step 3 :-
# Calling cleanup
cleanup "$@"

# Step 4 :-
# Exit
exit 0

######################################################################################################################
###############********************   EXECUTION OF THE SCRIPT ENDS HERE   *********************#######################
######################################################################################################################
