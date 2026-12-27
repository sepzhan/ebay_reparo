#!/bin/bash
#
# Gather HW data for Multi-SKU modeling in Stratus/ODB and saves it in facts.yaml.
# Installs no additional packages.  Does not require root to run and does not require ruby.
# 
# tsambar, 2/4/14
#
# This script attempts to build a "bash-only" facts.sh script that will generate facts.yaml 
# output in the same format as:
#
#   https://github.scm.corp.ebay.com/korekhov/minios/tree/master/local
#
# It also piggy-backs off this script:
#
#   https://github.scm.corp.ebay.com/cloud-compute-management/cmosp/blob/develop/osp/OSPSystemTools/AgentDiscoverOsInfo/discover_os_info/cronus/scripts/discover_os_info.py
#
#  TODO:
#       Assume sudo is available and finish the cpu/memory and interfaces queries
#       found in discover_os and facts.sh.  Up to now, no sudo was necessary...
#

if [ "$1" = "-d" ]; then
        set -x
fi

OS=`uname`
MYOS="unknown"
echo "Running on $OS OS, `hostname`, `date`"
case $OS in
    Linux)
        uname -v | grep -i ubuntu > /dev/null
        if [ $? -ne 0 ]; then
            vmware -v >/dev/null 2>&1
            if [ $? -eq 0 ]; then
                MYOS="esx"
            else
                if [ -f /etc/centos-release ] || [ `grep -i centos /etc/redhat-release > /dev/null 2>&1; echo $?` -eq 0 ]; then
                    MYOS="centos"
                else
                    MYOS="redhat"
                fi
            fi
        else
            MYOS="ubuntu"
        fi
    ;;
    SunOS)
        MYOS="solaris"
    ;;
    Darwin)
        MYOS="macos"
    ;;
    *)
        echo "ERROR: Not supported OS $OS!"
        exit 1
    ;;
esac

echo "Generating for $MYOS OS, `hostname`, `date`"
printf "  fqdn: %s\n" `hostname -f`
printf "  hostname: %s\n" `hostname`
printf "  kernel: %s\n" `uname -s`
printf "  kernelrelease: \"%s\"\n" `uname -r`

if [ -f "/etc/resolv.conf" ]; then
    NAMESERVERS=($(cat /etc/resolv.conf  | grep -v '^#' | grep nameserver | awk '{print $2}'))
    DNSS=0
    OFS=${IFS}
    IFS=$'\n';
    for dns in  "${NAMESERVERS[@]}"; do
        DNSS=$[$DNSS +1]
        if [ "$DNSS" = "1" ]; then
            printf "  primarydns: %s\n" "$dns"
        fi
        if [ "$DNSS" = "2" ]; then
            printf "  secondarydns: %s\n" "$dns"
        fi
    done
    IFS=${OFS}
fi

# Find our boot/pxe NIC's MAC
BOOTMAC=""
if [ -f "/proc/cmdline" ]; then
    CMDLINE=$(cat /proc/cmdline)
    for arg in $CMDLINE; do
        var1=$(echo $arg | cut -f1 -d=)
        var2=$(echo $arg | cut -f2 -d=)
        if [[ $var1 =~ "BOOTIF" ]]; then
            BOOTMAC=$(echo $var2 | awk '{gsub("-", ":")}1'|tr '[:upper:]' '[:lower:]')
            if [[ $BOOTMAC =~ ^01\:* ]] ; then
                BOOTMAC=$(echo $BOOTMAC | awk '{gsub("^01:", "")}1')
            fi
        fi
    done
fi

## Generate interfaces information
NICS=0
IGNOREIF="lo lo0 vswif sit tun"

hexmask_to_ip() {
    # loop through $hexmask in pairs
    hexmask=$1
    ip=""
    for (( i=2; i<${#hexmask}; i+=2 )); do
        if (( $i > 2 )); then
            # use a . to separate octets
            # but don't print a leading .
            ip="$ip."
        fi
        printf -v val "%d" "0x${1:$i:2}" 
        ip="$ip$val"
    done
    echo $ip
}

generate_eth() {
    OFS=${IFS}
    IFS=$'\n';
    if [ -f "/sbin/ethtool" ]; then
        ETHTOOL=(`/sbin/ethtool -i $2`)
        ETHSPEED=(`/sbin/ethtool $2`)
    else 
        # Backup for testing only (delete: tsambar)
        ETHTOOL=($(echo "driver: igb\nversion: 1.3.19.12.2-1vmw\nfirmware-version: 1.4-3\nbus-info: 0000:01:00.0"))
        ETHSPEED=($(echo "Settings for vmnic0:\n Supported ports: [ TP ]\nSupported link modes:   10baseT/Half 10baseT/Full\n 100baseT/Half 100baseT/Full\n 1000baseT/Full\n Supports auto-negotiation: Yes\n Advertised link modes:  10baseT/Half 10baseT/Full\n 100baseT/Half 100baseT/Full\n 1000baseT/Full\n Advertised auto-negotiation: Yes\n Speed: 1000Mb/s\n Duplex: Full\n Port: Twisted Pair\n PHYAD: 1\n Transceiver: internal\n Auto-negotiation: on\n Supports Wake-on: umbg\n Wake-on: g\n Current message level: 0x00000007 (7)\n Link detected: yes"))
    fi
    for line in  "${ETHTOOL[@]}"; do
        var1=$(echo $line | cut -f1 -d:)
        var2=$(echo $line | cut -f2 -d ' ')
        if [[ $var1 =~ "bus-info" ]]; then
            printf "  nic%s_pcislot: \"%s\"\n" "$1" "$var2"
        fi
        if [[ $var1 = "firmware-version" ]]; then
            printf "  nic%s_version: \"%s\"\n" "$1" "$var2"
        fi
    done

    for line in  "${ETHSPEED[@]}"; do
        var1=$(echo $line | cut -f1 -d: | sed 's/^[[:space:]]*//g')
        var2=$(echo $line | cut -f2 -d: | sed 's/^[[:space:]]*//g')
        if [[ $var1 = "Speed" ]]; then
            printf "  nic%s_speed: \"%s\"\n" "$1" "$var2"
        fi
        if [[ $var1 = "Link detected" ]]; then
            printf "  nic%s_link: \"%s\"\n" "$1" "$var2"
        fi
    done
    IFS=${OFS}
}

generate_nic() {
    for device in $1; do
        if ! [[ $IGNOREIF =~ (^| )$device($| ) ]]; then
            if [ $MYOS = "macos" ]; then
                inet=`ifconfig $device | grep -o -e "inet [^ ]*" | grep -o -E "[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}"`
                mask=$(hexmask_to_ip `ifconfig $device | grep -o -e "netmask [^ ]*" | grep -o -e "[^ ]*$"`)
            else
                inet=`ifconfig $device | grep -o -e "inet addr:[^ ]*" | grep -o -E "[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}"`
                mask=`ifconfig $device | grep -o -e "Mask:[^ ]*" | grep -o -e "[^:]*$"`
            fi
            mac=`ifconfig $device | grep -o -E "([[:xdigit:]]{1,2}:){5}[[:xdigit:]]{1,2}"`
            if [ "$inet" != "" -a "$mac" != "" ]; then
                NICS=$[$NICS +1]
                link="yes"
                printf "  nic%s_device: %s\n" "$NICS" "$device"
                if [ "$mac" = "$BOOTMAC" ]; then
                    printf "  nic%s_bootif: \"yes\"\n" "$NICS"
                fi
                printf "  nic%s_ipaddress: %s\n" "$NICS" "$inet"
                printf "  nic%s_macaddress: \"%s\"\n" "$NICS" "$mac"
                printf "  nic%s_netmask: \"%s\"\n" "$NICS" "$mask"
                IFS=. read -r i1 i2 i3 i4 <<< "$inet"
                IFS=. read -r m1 m2 m3 m4 <<< "$mask"
                printf "  nic%s_network: \"%d.%d.%d.%d\"\n" "$NICS" "$((i1 & m1))" "$(($i2 & m2))" "$((i3 & m3))" "$((i4 & m4))"
                generate_eth "$NICS" "$device"
            fi
        fi
    done
}

case $MYOS in
    esx|redhat|ubuntu)
        INTERFACES=`ifconfig -a | grep -o -e "[a-z][a-z]*[0-9]*[ ]*Link" | perl -pe "s|^([a-z]*[0-9]*)[ ]*Link|\1|"`
    ;;
    macos)
        INTERFACES=`ifconfig -a | grep -o -e "[a-z0-9]*:[ ]*flags" | perl -pe "s|^([a-z0-9]*):[ ]*flags|\1|"`
    ;;
    centos|solaris)
        echo "ERROR: Solaris interfaces not supported:  Try /usr/sbin/dladm and split on each line"
        exit 1
    ;;
esac

for interface in $INTERFACES; do
    generate_nic "$interface"
done

if [ -f "/proc/partitions" ]; then
    totaldisk=$(cat /proc/partitions | grep -w 'sda' | awk '/sda/ {print $3}')
    printf "  totaldisk: \"%s\"\n" "$totaldisk"
fi

if [ -f "/proc/meminfo" ]; then
    MEMINFO=$(cat /proc/meminfo)
    for arg in $MEMINFO; do
        var1=$(echo $arg | cut -f1 -d: | sed 's/^[[:space:]]*//g')
        var2=$(echo $arg | cut -f2 -d: | sed 's/^[[:space:]]*//g')
        if [[ $var1 =~ "MemTotal" ]]; then
            printf "  memorytotal: \"%s\"\n" "$var2"
        fi
        if [[ $var1 =~ "MemFree" ]]; then
            printf "  memoryfree: \"%s\"\n" "$var2"
        fi
    done
fi

if [ -f "/proc/cpuinfo" ]; then
    cores=""
    PROCESSORS=0
    CPUINFO=$(cat /proc/cpuinfo)
    for arg in $CPUINFO; do
        var1=$(echo $arg | cut -f1 -d: | sed 's/^[[:space:]]*//g')
        var2=$(echo $arg | cut -f2 -d: | sed 's/^[[:space:]]*//g')
        if [[ $var1 =~ "model name" ]]; then
            printf "  processor%s: \"%s\"\n" "$PROCESSORS" "$var2"
            PROCESSORS=$[$PROCESSORS +1]
        fi
        if [[ $var1 =~ "cpu cores" ]]; then
            cores=$var2
        fi
    done
    if [[ "$cores" != "" ]]; then
        printf "  core_count: \"%s\"\n" "$cores"
    fi
fi

exit 0
