#!/bin/bash
set -x

if [ $# -ne 3 ]
then
    echo "Usage: `basename $0` <vm_uuid> <vm_ip> <username>"
    exit 1
fi

VM_UUID=$1
VM_IP=$2
USERNAME=$3
VM_DIR=/var/lib/nova/instances
VM_XML=libvirt.xml
UBUNTU_INT_CONF=/etc/network/interfaces
REDHAT_INT_CONF=/etc/sysconfig/network-scripts/ifcfg-eth0
LDAP_URI="ldaps://ldap.corp.ebay.com"
RET_INT=0
RET_CLOUDINIT=0
RET_SSSD=0
TIMESTAMP=$(date +%Y-%m-%d)
LOG_FILE=/var/log/vm_remediation
LOG_PREFIX="$TIMESTAMP $VM_UUID"
declare -i ERROR_COUNT=0


PRINTING ()
{
    echo "$1"
    echo "$LOG_PREFIX $1" >> $LOG_FILE
}

CHECK_RESULT ()
{
    if [ $? -eq 0 ]; then
        PRINTING "Success - $1"
    else
        PRINTING "Failed - $1"
        ERROR_COUNT=$ERROR_COUNT+1
    fi
}

GET_GTW_BROADCAST_IP ()
{
    VM_IP_PREFIX=${VM_IP%.*}
    VM_GTW_IP="${VM_IP_PREFIX}.1"
    VM_BROADCAST_IP="${VM_IP_PREFIX}.255"
}

BACKUP_CONF_FILE ()
{
    FILE_NAME=$1
    FILE_PATH=${FILE_NAME%/*}
    FILE_BASENAME=${FILE_NAME##*/}
    PRINTING "Start to backup $FILE_NAME"
    if [ ! -d "/tmp/$VM_UUID" ]; then
        mkdir -p /tmp/$VM_UUID
    fi
    virt-copy-out -d ${VM_DOMAINNAME} $FILE_NAME /tmp/$VM_UUID
    cp /tmp/$VM_UUID/$FILE_BASENAME /tmp/$VM_UUID/$FILE_BASENAME-$TIMESTAMP
    virt-copy-in -d ${VM_DOMAINNAME} /tmp/$VM_UUID/$FILE_BASENAME-$TIMESTAMP $FILE_PATH
    CHECK_RESULT "Backup $FILE_NAME"
}

UPDATE_UBUNTU_INT_CONF ()
{
    GET_GTW_BROADCAST_IP
    CUR_VM_INT_MODE=$(virt-cat -d ${VM_DOMAINNAME} ${UBUNTU_INT_CONF} | grep 'iface eth0 inet' | awk '{print $4}')
    if [ "$CUR_VM_INT_MODE" = "static" ]; then
        CUR_VM_IP=$(virt-cat -d ${VM_DOMAINNAME} ${UBUNTU_INT_CONF} | grep -A 5 eth0 | grep address | awk '{print $2}')
        CUR_VM_BROADCAST_IP=$(virt-cat -d ${VM_DOMAINNAME} ${UBUNTU_INT_CONF} | grep -A 5 eth0 | grep broadcast | awk '{print $2}')
        CUR_VM_GTW_IP=$(virt-cat -d ${VM_DOMAINNAME} ${UBUNTU_INT_CONF} | grep -A 5 eth0 | grep gateway | awk '{print $2}')
        if [ "$CUR_VM_IP" != "$VM_IP" ] || [ "$CUR_VM_BROADCAST_IP" != "$VM_BROADCAST_IP" ] || [ "$CUR_VM_GTW_IP" != "$VM_GTW_IP" ]; then
            BACKUP_CONF_FILE "${UBUNTU_INT_CONF}"
            PRINTING "Start to update ${UBUNTU_INT_CONF}"
            ADDRESS_PATTERN="s/address.*/address $VM_IP/"
            BROADCAST_PATTERN="s/broadcast.*/broadcast $VM_BROADCAST_IP/"
            GATEWAY_PATTERN="s/gateway.*/gateway $VM_GTW_IP/"
            virt-edit -d ${VM_DOMAINNAME} $UBUNTU_INT_CONF -e "$ADDRESS_PATTERN"
            virt-edit -d ${VM_DOMAINNAME} $UBUNTU_INT_CONF -e "$BROADCAST_PATTERN"
            virt-edit -d ${VM_DOMAINNAME} $UBUNTU_INT_CONF -e "$GATEWAY_PATTERN"
            CHECK_RESULT "Update ${UBUNTU_INT_CONF}"
        fi
    else
        BACKUP_CONF_FILE "${UBUNTU_INT_CONF}"
        PRINTING "Start to update ${UBUNTU_INT_CONF}"
        echo > /tmp/$VM_UUID/$FILE_BASENAME
        cat >> /tmp/$VM_UUID/$FILE_BASENAME << EOF
auto lo
iface lo inet loopback
auto eth0

iface eth0 inet static
    address ${VM_IP}
    netmask 255.255.255.0
    broadcast ${VM_BROADCAST_IP}
    gateway ${VM_GTW_IP}
EOF
        virt-copy-in -d ${VM_DOMAINNAME} /tmp/$VM_UUID/$FILE_BASENAME $FILE_PATH
        CHECK_RESULT "Update ${UBUNTU_INT_CONF}"
    fi
}

UPDATE_REDHAT_INT_CONF ()
{
    GET_GTW_BROADCAST_IP
    CUR_VM_BOOTPROTO=$(virt-cat -d ${VM_DOMAINNAME} ${REDHAT_INT_CONF} | grep BOOTPROTO | awk -F'=' '{print $2}')
    if [ "$CUR_VM_BOOTPROTO" = "static" ]; then
        CUR_VM_IP=$(virt-cat -d ${VM_DOMAINNAME} ${REDHAT_INT_CONF} | grep IPADDR | awk -F'=' '{print $2}')
        CUR_VM_BROADCAST_IP=$(virt-cat -d ${VM_DOMAINNAME} ${REDHAT_INT_CONF} | grep BROADCAST | awk -F'=' '{print $2}')
        CUR_VM_GTW_IP=$(virt-cat -d ${VM_DOMAINNAME} ${REDHAT_INT_CONF} | grep GATEWAY | awk -F'=' '{print $2}')
        CUR_VM_ONBOOT=$(virt-cat -d ${VM_DOMAINNAME} ${REDHAT_INT_CONF} | grep ONBOOT | awk -F'=' '{print $2}')
        if [ "$CUR_VM_IP" != "$VM_IP" ] || [ "$CUR_VM_BROADCAST_IP" != "$VM_BROADCAST_IP" ] || [ "$CUR_VM_GTW_IP" != "$VM_GTW_IP" ] || [ "CUR_VM_ONBOOT" != "yes" ]; then
            BACKUP_CONF_FILE "${REDHAT_INT_CONF}"
            PRINTING "Start to update ${REDHAT_INT_CONF}"
            ADDRESS_PATTERN="s/IPADDR.*/IPADDR=$VM_IP/"
            BROADCAST_PATTERN="s/BROADCAST.*/BROADCAST=$VM_BROADCAST_IP/"
            GATEWAY_PATTERN="s/GATEWAY.*/GATEWAY=$VM_GTW_IP/"
            ONBOOT_PATTERN="s/ONBOOT.*/ONBOOT=yes/"
            virt-edit -d ${VM_DOMAINNAME} $REDHAT_INT_CONF -e "$ADDRESS_PATTERN"
            virt-edit -d ${VM_DOMAINNAME} $REDHAT_INT_CONF -e "$BROADCAST_PATTERN"
            virt-edit -d ${VM_DOMAINNAME} $REDHAT_INT_CONF -e "$GATEWAY_PATTERN"
            virt-edit -d ${VM_DOMAINNAME} $REDHAT_INT_CONF -e "$ONBOOT_PATTERN"
            CHECK_RESULT "Update ${REDHAT_INT_CONF}"
        fi
    else
        BACKUP_CONF_FILE "${REDHAT_INT_CONF}"
        PRINTING "Start to update ${REDHAT_INT_CONF}"
        echo > /tmp/$VM_UUID/$FILE_BASENAME
        cat >> /tmp/$VM_UUID/$FILE_BASENAME << EOF
BROADCAST=${VM_BROADCAST_IP}
NETMASK=255.255.255.0
BOOTPROTO=static
DEVICE=eth0
IPADDR=${VM_IP}
GATEWAY=${VM_GTW_IP}
ONBOOT=yes
EOF
        virt-copy-in -d ${VM_DOMAINNAME} /tmp/$VM_UUID/$FILE_BASENAME $FILE_PATH
        CHECK_RESULT "Update ${REDHAT_INT_CONF}"
    fi
}

UPDATE_CLOUDINIT_CONF ()
{
    PRINTING "Start to update cloud-init config file"
    PATTERN="s/^/#/"
    if [ "$(virt-cat -d ${VM_DOMAINNAME} /etc/init/cloud-init.conf | grep -v '#' | grep -v '^$')" != "" ]; then
        BACKUP_CONF_FILE /etc/init/cloud-init.conf
        virt-edit -d ${VM_DOMAINNAME} /etc/init/cloud-init.conf -e $PATTERN
        CHECK_RESULT "Update cloud-init.conf file"
    fi
    if [ "$(virt-cat -d ${VM_DOMAINNAME} /etc/init/cloud-init-local.conf | grep -v '#' | grep -v '^$')" != "" ]; then
        BACKUP_CONF_FILE /etc/init/cloud-init-local.conf
        virt-edit -d ${VM_DOMAINNAME} /etc/init/cloud-init-local.conf -e $PATTERN
        CHECK_RESULT "Update cloud-init-local.conf file"
    fi
    if [ "$(virt-cat -d ${VM_DOMAINNAME} /etc/init/cloud-init-container.conf | grep -v '#' | grep -v '^$')" != "" ]; then
        BACKUP_CONF_FILE /etc/init/cloud-init-container.conf
        virt-edit -d ${VM_DOMAINNAME} /etc/init/cloud-init-container.conf -e $PATTERN
        CHECK_RESULT "Update cloud-init-container.conf file"
    fi
    if [ "$(virt-cat -d ${VM_DOMAINNAME} /etc/init/cloud-init-nonet.conf | grep -v '#' | grep -v '^$')" != "" ]; then
        BACKUP_CONF_FILE /etc/init/cloud-init-nonet.conf
        virt-edit -d ${VM_DOMAINNAME} /etc/init/cloud-init-nonet.conf -e $PATTERN
        CHECK_RESULT "Update cloud-init-nonet.conf file"
    fi
}

UPDATE_SSSD_CONF ()
{
    CUR_LDAP_URI=$(virt-cat -d ${VM_DOMAINNAME} /etc/sssd/sssd.conf | grep ldap_uri | awk -F'=' '{print $2}')
    if [ "$CUR_LDAP_URI" = "" ]; then
        PRINTING "WARNNING: Not found /etc/sssd/sssd.conf file"
    elif [[ ! "$CUR_LDAP_URI" =~ "$LDAP_URI" ]]; then
        BACKUP_CONF_FILE /etc/sssd/sssd.conf
        PRINTING "Start to replace ldap_uri in sssd.conf file"
        PATTERN="s#ldap_uri.*#ldap_uri = $LDAP_URI#"
        virt-edit -d ${VM_DOMAINNAME} /etc/sssd/sssd.conf -e "$PATTERN"
        CHECK_RESULT "Replace ldap_uri in sssd.conf file"
    fi
}

UPDATE_LDAPUSER_CONF ()
{
    CUR_LDAP_CONF=$(virt-cat -d ${VM_DOMAINNAME} /etc/sudoers.d/ldapuser)
    if [ "$CUR_LDAP_CONF" = "" ]; then
        PRINTING "WARNNING: Not found /etc/sudoers.d/ldapuser file"
    elif [[ ! "$CUR_LDAP_CONF" =~ "$USERNAME" ]]; then
        BACKUP_CONF_FILE /etc/sudoers.d/ldapuser
        PRINTING "Start to add user $USERNAME in /etc/sudoers.d/ldapuser file"
        echo "$USERNAME ALL=(ALL) ALL" >> /tmp/$VM_UUID/$FILE_BASENAME
        virt-copy-in -d ${VM_DOMAINNAME} /tmp/$VM_UUID/$FILE_BASENAME $FILE_PATH
        CHECK_RESULT "Add user $USERNAME in /etc/sudoers.d/ldapuser file"
    fi
}

UPDATE_ACCESS_CONF ()
{
    CUR_ACCESS_CONF=$(virt-cat -d ${VM_DOMAINNAME} /etc/security/access.conf)
    if [ "$CUR_ACCESS_CONF" = "" ]; then
        PRINTING "WARNNING: Not found /etc/security/access.conf file"
    elif [[ ! "$CUR_ACCESS_CONF" =~ "$USERNAME" ]]; then
        BACKUP_CONF_FILE /etc/security/access.conf
        PRINTING "Start to add user $USERNAME in /etc/security/access.conf file"
        echo "+:$USERNAME:ALL " >>  /tmp/$VM_UUID/$FILE_BASENAME
        virt-copy-in -d ${VM_DOMAINNAME} /tmp/$VM_UUID/$FILE_BASENAME $FILE_PATH
        CHECK_RESULT "Add user $USERNAME in /etc/security/access.conf file"
    fi
}

UPDATE_SOURCE_LIST ()
{
	$(cat /etc/issue | grep 12.04)
	if [ $? -eq 0 ]; then
		echo "deb http://installsvc.vip.ebay.com/images/ubuntu/precise-updates precise-updates main" >> /etc/apt/sources.list
	else
		echo "deb http://installsvc.vip.ebay.com/images/ubuntu/trusty-updates trusty-updates main" >> /etc/apt/sources.list
	fi
	apt-get update
}


PRINTING "Start network injection for VM $VM_UUID"
export DEBIAN_FRONTEND=noninteractive
apt-get install -y libguestfs-tools
apt-get install -y guestfish
GUESTFISH_PATH=`which guestfish`
UPDATE_SOURCE_LIST
update-guestfs-appliance
if [ $? -ne 0 ] || [ "$GUESTFISH_PATH" = "" ]; then
    PRINTING "WARNNING: Failed to update-guestfs-appliance"
fi

VM_LIBXML=$(find ${VM_DIR} -iname ${VM_XML} -exec grep -l ${VM_UUID} {} \;)
#echo ${VM_LIBXML}
#/var/lib/nova/instances/e9983617-6edc-4418-9353-5a765b81c3db/libvirt.xml
if [ "${VM_LIBXML}" = "" ]; then
    PRINTING "ERROR: Can not find VM ${VM_UUID} on this HV"
    exit 1
fi

VM_DOMAINNAME=$(grep instance ${VM_LIBXML} | grep name | grep -o '>.*<'| tr -d '>' | tr -d '<')
#echo ${VM_DOMAINNAME}
#instance-000953cb

VM_OS=$(virt-cat -d ${VM_DOMAINNAME} /etc/issue)
if [ $? != 0 ] || [ "$VM_OS" = "" ]; then
	PRINTING VM_OS
    PRINTING "ERROR: Failed to find VM_OS"
    PRINTING "Network injection for VM ${VM_UUID} failed"
    exit 1
elif [[ ${VM_OS} =~ [U|u]buntu ]]; then
    if [[ ${VM_OS} =~ "12.04" ]]; then
        UPDATE_CLOUDINIT_CONF
    fi
    UPDATE_UBUNTU_INT_CONF
    UPDATE_SSSD_CONF
    UPDATE_LDAPUSER_CONF
    UPDATE_ACCESS_CONF
elif [[ ${VM_OS} =~ [R|r]ed ]]; then
    UPDATE_REDHAT_INT_CONF
    UPDATE_SSSD_CONF
    UPDATE_LDAPUSER_CONF
    UPDATE_ACCESS_CONF
elif [[ ${VM_OS} =~ [C|c]ent[O|o][S|s] ]]; then
    UPDATE_REDHAT_INT_CONF
    UPDATE_SSSD_CONF
    UPDATE_LDAPUSER_CONF
    UPDATE_ACCESS_CONF
else
    PRINTING "Unknown error"
    exit 1
fi

if [ $ERROR_COUNT -eq 0 ]; then
    PRINTING "Network injection for VM ${VM_UUID} completed"
    exit 0
else
    PRINTING "Network injection for VM ${VM_UUID} failed"
    exit 1
fi

set +x