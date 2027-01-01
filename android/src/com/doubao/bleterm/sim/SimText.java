package com.doubao.bleterm.sim;

/**
 * 纯文本素材库：真机上那些又长又固定的输出（版本、接口、ARP、MAC、VLAN、STP、环境、SNMP 统计…）。
 * 按华为 VRP / 华三 Comware 7 各自措辞分开写，别混用。
 */
final class SimText {

    private SimText() {
    }

    // ================= 版本 =================

    static String version(boolean huawei, String host) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Huawei Versatile Routing Platform Software\r\n");
            b.append("VRP (R) software, Version 5.170 (S5720 V200R019C10SPC500)\r\n");
            b.append("Copyright (C) 2000-2019 HUAWEI TECH CO., LTD\r\n");
            b.append("HUAWEI S5720-28X-SI Routing Switch uptime is 12 weeks, 3 days, 4 hours, 9 minutes\r\n");
            b.append("\r\n");
            b.append("S5720-28X-SI(Master) 1 : uptime is 12 weeks, 3 days, 4 hours, 8 minutes\r\n");
            b.append("        StartupTime 2026/10/08   09:12:33\r\n");
            b.append("        Memory Size    : 512 M bytes\r\n");
            b.append("        Flash Memory   : 512 M bytes\r\n");
            b.append("        DDR Memory     : 512 M bytes\r\n");
            b.append("        Pcb           Version : GLH1S5720SXSI01\r\n");
            b.append("        BootROM       Version : 020a.0007\r\n");
            b.append("        BootLoad      Version : 020a.0007\r\n");
            b.append("        CPLD          Version : 020a.0007\r\n");
            b.append("        Software      Version : V200R019C10SPC500\r\n");
        } else {
            b.append("H3C Comware Software, Version 7.1.070, Release 6126P02\r\n");
            b.append("Copyright (c) 2004-2021 New H3C Technologies Co., Ltd. All rights reserved.\r\n");
            b.append("H3C S5130S-28P-EI uptime is 3 weeks, 1 day, 2 hours, 18 minutes\r\n");
            b.append("Last reboot reason : User reboot\r\n");
            b.append("\r\n");
            b.append("Boot image: flash:/s5130s_ei-cmw710-boot-r6126p02.bin\r\n");
            b.append("Boot image version: 7.1.070, Release 6126P02\r\n");
            b.append("  Compiled Sep 18 2021 11:00:00\r\n");
            b.append("System image: flash:/s5130s_ei-cmw710-system-r6126p02.bin\r\n");
            b.append("System image version: 7.1.070, Release 6126P02\r\n");
            b.append("  Compiled Sep 18 2021 11:00:00\r\n");
            b.append("\r\n");
            b.append("CPU type: MIPS64  Memory Size: 512M bytes  Flash Size: 256M bytes\r\n");
            b.append("PCB 1 Version: Ver.B  CPLD 1 Version: 001  Bootrom Version: 149\r\n");
        }
        return b.toString();
    }

    // ================= 接口 =================

    static String interfacesBrief(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("PHY: Physical\r\n");
            b.append("*down: administratively down\r\n");
            b.append("(l): loopback\r\n");
            b.append("(s): spoofing\r\n");
            b.append("(b): BFD down\r\n");
            b.append("(e): ETHOAM down\r\n");
            b.append("(d): Dampening Suppressed\r\n");
            b.append("Interface                   PHY     Protocol InUti OutUti   inErrors  outErrors\r\n");
            b.append("GigabitEthernet0/0/1        up      up          1%     1%          0          0\r\n");
            b.append("GigabitEthernet0/0/2        down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/3        up      up          3%     2%          0          0\r\n");
            b.append("GigabitEthernet0/0/4        up      up         12%     9%          0          0\r\n");
            b.append("GigabitEthernet0/0/5        *down   down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/6        down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/7        up      up          0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/8        up      up          0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/9        down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/10       down    down        0%     0%          0          0\r\n");
            b.append("GigabitEthernet0/0/11       up      up          2%     2%          0          0\r\n");
            b.append("GigabitEthernet0/0/12       down    down        0%     0%          0          0\r\n");
            b.append("Vlanif1                     up      up          --     --          0          0\r\n");
            b.append("Vlanif10                    up      up          --     --          0          0\r\n");
            b.append("NULL0                       up      up(s)       0%     0%          0          0\r\n");
        } else {
            b.append("Brief information on interfaces in bridge mode:\r\n");
            b.append("Link: ADM - administratively down; Stby - standby\r\n");
            b.append("Speed: (a) - auto\r\n");
            b.append("Duplex: (a)/A - auto; H - half; F - full\r\n");
            b.append("Type: A - access; T - trunk; H - hybrid\r\n");
            b.append("Interface            Link Speed   Duplex Type PVID Description\r\n");
            b.append("GE1/0/1              UP   1G(a)   F(a)   T    1    uplink-to-core\r\n");
            b.append("GE1/0/2              DOWN auto    A      A    1    --\r\n");
            b.append("GE1/0/3              UP   1G(a)   F(a)   A    10   office-pc-01\r\n");
            b.append("GE1/0/4              UP   1G(a)   F(a)   A    10   office-pc-02\r\n");
            b.append("GE1/0/5              UP   100M(a) F(a)   A    10   printer\r\n");
            b.append("GE1/0/6              DOWN auto    A      A    1    --\r\n");
            b.append("GE1/0/7              UP   1G(a)   F(a)   A    20   ap-3f\r\n");
            b.append("GE1/0/8              DOWN auto    A      A    1    --\r\n");
            b.append("GE1/0/9              UP   1G(a)   F(a)   A    20   camera-gate\r\n");
            b.append("GE1/0/10             DOWN auto    A      A    1    --\r\n");
            b.append("GE1/0/11             UP   1G(a)   F(a)   A    20   ap-4f\r\n");
            b.append("GE1/0/12             UP   1G(a)   F(a)   A    20   nas\r\n");
        }
        return b.toString();
    }

    /** 单个接口的详细状态；desc 为空时按位置给个默认描述 */
    static String interfaceDetail(boolean huawei, String dev, String desc, String ip, boolean down) {
        StringBuilder b = new StringBuilder();
        String d = desc == null || desc.isEmpty() ? "to-access-switch" : desc;
        if (huawei) {
            b.append(dev).append(" current state : ").append(down ? "DOWN" : "UP").append("\r\n");
            b.append("Line protocol state : ").append(down ? "DOWN" : "UP").append("\r\n");
            b.append("Description : ").append(d).append("\r\n");
            b.append("Switch Port Mode: ").append(dev.contains("Vlanif") ? "-\r\n"
                    : dev.contains("/1") ? "trunk\r\n" : "access\r\n");
            if (ip != null && !ip.isEmpty()) b.append("Internet Address is ").append(ip).append("\r\n");
            b.append("Maximum Transmit Unit : 1500\r\n");
            b.append("Speed : 1000 Mbps\r\n");
            b.append("Loopback: NONE\r\n");
            b.append("Duplex: FULL\r\n");
            b.append("Negotiation: ENABLE\r\n");
            b.append("Last physical up time   : 2026-12-20 09:31:12\r\n");
            b.append("Last physical down time : 2026-12-19 22:04:55\r\n");
            b.append("Current system time: 2027-01-01 09:20:41\r\n");
            b.append("Statistics last cleared: 2026-12-20 09:31:12\r\n");
            b.append("\r\n");
            b.append("Last 300 seconds input rate: 1024 bits/sec, 2 packets/sec\r\n");
            b.append("Last 300 seconds output rate: 2048 bits/sec, 3 packets/sec\r\n");
            b.append("Input: 12876 packets, 1843123 bytes\r\n");
            b.append("  Unicast: 12000, Multicast: 876\r\n");
            b.append("  Broadcast: 0, Jumbo: 0, Discard: 0, Total Error: 0\r\n");
            b.append("  CRC: 0, Giants: 0, Jabbers: 0, Fragments: 0, Runts: 0\r\n");
            b.append("Output: 15022 packets, 2214356 bytes\r\n");
            b.append("  Unicast: 14000, Multicast: 1022\r\n");
        } else {
            b.append(dev).append("\r\n");
            b.append("Current state: ").append(down ? "DOWN" : "UP").append("\r\n");
            b.append("Line protocol state: ").append(down ? "DOWN" : "UP").append("\r\n");
            if (ip != null && !ip.isEmpty()) b.append("Internet address: ").append(ip).append(" (primary)\r\n");
            b.append("IP packet frame type: PKTFMT_ETHNT_2, hardware address: 00e0-fc12-3456\r\n");
            b.append("Description: ").append(d).append("\r\n");
            b.append("Bandwidth: 1000000 kbps\r\n");
            b.append("Media type: Copper, Duplex: Full(a)\r\n");
            b.append("Port link-type: trunk\r\n");
            b.append("  VLAN permitted: 1, 10, 20\r\n");
            b.append("  Trunk port encapsulation: IEEE 802.1q\r\n");
            b.append("Port priority: 0\r\n");
            b.append("Last link flapping: 11 days 3 hours 12 minutes ago\r\n");
            b.append("Last clearing of counters: 17:41:22 2026/12/20\r\n");
            b.append("Peak input rate: 4096 bytes/sec, at 2026-12-28 10:22:31\r\n");
            b.append("Peak output rate: 8192 bytes/sec, at 2026-12-28 10:22:31\r\n");
            b.append("Input (total):  12876 packets, 1843123 bytes\r\n");
            b.append("         12000 unicasts, 876 broadcasts, 0 multicasts, 0 pauses\r\n");
            b.append("Output (total): 15022 packets, 2214356 bytes\r\n");
            b.append("         14000 unicasts, 0 broadcasts, 1022 multicasts, 0 pauses\r\n");
        }
        return b.toString();
    }

    // ================= 路由 / ARP / MAC / VLAN =================

    static String routes(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Route Flags: R - relay, D - download to fib\r\n");
            b.append("------------------------------------------------------------------------------\r\n");
            b.append("Routing Tables: Public\r\n");
            b.append("         Destinations : 6        Routes : 6\r\n");
            b.append("\r\n");
            b.append("Destination/Mask    Proto   Pre  Cost      Flags NextHop         Interface\r\n");
            b.append("\r\n");
            b.append("        0.0.0.0/0   Static  60   0          RD   192.168.1.254   Vlanif1\r\n");
            b.append("      10.10.10.0/24 Direct  0    0           D   10.10.10.1      Vlanif10\r\n");
            b.append("      10.10.10.1/32 Direct  0    0           D   127.0.0.1       Vlanif10\r\n");
            b.append("    192.168.1.0/24 Direct  0    0           D   192.168.1.1     Vlanif1\r\n");
            b.append("    192.168.1.1/32 Direct  0    0           D   127.0.0.1       Vlanif1\r\n");
            b.append("  192.168.1.255/32 Direct  0    0           D   127.0.0.1       Vlanif1\r\n");
        } else {
            b.append("Destinations : 6    Routes : 6\r\n");
            b.append("\r\n");
            b.append("Destination/NextHop     Protocol Pre Cost  Interface\r\n");
            b.append("0.0.0.0/0                Static   60  0     Vlan-interface1\r\n");
            b.append("                         nexthop 192.168.1.254\r\n");
            b.append("10.10.10.0/24            Direct   0   0     Vlan-interface10\r\n");
            b.append("                         nexthop 10.10.10.1\r\n");
            b.append("10.10.10.1/32            Direct   0   0     Vlan-interface10\r\n");
            b.append("192.168.1.0/24           Direct   0   0     Vlan-interface1\r\n");
            b.append("192.168.1.1/32           Direct   0   0     Vlan-interface1\r\n");
            b.append("192.168.1.255/32         Direct   0   0     Vlan-interface1\r\n");
        }
        return b.toString();
    }

    static String arp(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("IP ADDRESS      MAC ADDRESS     EXPIRE(M) TYPE        INTERFACE   VPN-INSTANCE\r\n");
            b.append("                                          VLAN/CEVLAN\r\n");
            b.append("------------------------------------------------------------------------------\r\n");
            b.append("192.168.1.254   00e0-fc12-0001          10 D-0         Vlanif1\r\n");
            b.append("10.10.10.22     5489-98ab-cd01          11 D-0         Vlanif10\r\n");
            b.append("10.10.10.23     5489-98ab-cd02           9 D-0         Vlanif10\r\n");
            b.append("10.10.10.31     00e0-fc12-0020          12 D-0         Vlanif10\r\n");
            b.append("------------------------------------------------------------------------------\r\n");
            b.append("Total:5         Dynamic:4       Static:0     Interface:1\r\n");
        } else {
            b.append("Type: S-Static   D-Dynamic   O-Openflow   R-Rule   M-Multiport  I-Invalid\r\n");
            b.append("IP address      MAC address    VLAN/VSI name Interface/Link ID Aging Type\r\n");
            b.append("192.168.1.254   00e0-fc12-0001 1             Vlan-interface1   10    D\r\n");
            b.append("10.10.10.22     5489-98ab-cd01 10            GE1/0/3           11    D\r\n");
            b.append("10.10.10.23     5489-98ab-cd02 10            GE1/0/4            9    D\r\n");
            b.append("10.10.10.31     00e0-fc12-0020 10            Vlan-interface10  12    D\r\n");
            b.append("\r\nTotal number of entries: 4\r\n");
        }
        return b.toString();
    }

    static String mac(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("MAC Address Table of slot 0:\r\n");
            b.append("-------------------------------------------------------------------------------\r\n");
            b.append("MAC Address    VLAN/       PEVLAN CEVLAN Port            Type      LSP/LSR-ID\r\n");
            b.append("               VSI/SI                                              MAC-Tunnel\r\n");
            b.append("-------------------------------------------------------------------------------\r\n");
            b.append("00e0-fc12-3456 10          -      -      GE0/0/3         dynamic   0/-\r\n");
            b.append("00e0-fc12-3457 10          -      -      GE0/0/4         dynamic   0/-\r\n");
            b.append("00e0-fc12-3458 20          -      -      GE0/0/7         dynamic   0/-\r\n");
            b.append("00e0-fc12-3459 10          -      -      GE0/0/9         dynamic   0/-\r\n");
            b.append("5489-98ab-cd01 20          -      -      GE0/0/11        dynamic   0/-\r\n");
            b.append("-------------------------------------------------------------------------------\r\n");
            b.append("Total matching items on slot 0 displayed = 5\r\n");
        } else {
            b.append("MAC Address    VLAN ID  State          Port/Nickname      Aging\r\n");
            b.append("00e0-fc12-3456 10       Learned        GE1/0/3            Y\r\n");
            b.append("00e0-fc12-3457 10       Learned        GE1/0/4            Y\r\n");
            b.append("00e0-fc12-3458 20       Learned        GE1/0/7            Y\r\n");
            b.append("5489-98ab-cd01 20       Learned        GE1/0/11           Y\r\n");
            b.append("\r\nTotal number of MAC addresses: 4\r\n");
        }
        return b.toString();
    }

    static String vlanBrief(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("The total number of VLANs is 4\r\n");
            b.append("\r\n");
            b.append("VID  Status  Property      MAC-LRN  Statistics  Description     VLAN-Type\r\n");
            b.append("1    enable  default       enable   disable     default         common\r\n");
            b.append("10   enable  default       enable   disable     mgmt            common\r\n");
            b.append("20   enable  default       enable   disable     office          common\r\n");
            b.append("30   enable  default       enable   disable     guest           common\r\n");
        } else {
            b.append(" Total number of VLANs: 4\r\n");
            b.append("\r\n");
            b.append("VLAN ID: 1\r\n");
            b.append("  VLAN type: Default VLAN\r\n");
            b.append("  Description: VLAN 0001\r\n");
            b.append("  Tagged ports:   None\r\n");
            b.append("  Untagged ports: GE1/0/2  GE1/0/6  GE1/0/8  GE1/0/10\r\n");
            b.append("\r\n");
            b.append("VLAN ID: 10\r\n");
            b.append("  VLAN type: Static\r\n");
            b.append("  Description: mgmt\r\n");
            b.append("  Tagged ports:   GE1/0/1\r\n");
            b.append("  Untagged ports: GE1/0/3  GE1/0/4  GE1/0/5\r\n");
            b.append("\r\n");
            b.append("VLAN ID: 20\r\n");
            b.append("  VLAN type: Static\r\n");
            b.append("  Description: office\r\n");
            b.append("  Tagged ports:   GE1/0/1\r\n");
            b.append("  Untagged ports: GE1/0/7  GE1/0/9  GE1/0/11  GE1/0/12\r\n");
        }
        return b.toString();
    }

    static String stpBrief(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("MSTID  Port                        Role  STP State     Protection\r\n");
            b.append("    0  GigabitEthernet0/0/1        ROOT  FORWARDING    NONE\r\n");
            b.append("    0  GigabitEthernet0/0/3        DESI  FORWARDING    NONE\r\n");
            b.append("    0  GigabitEthernet0/0/4        DESI  FORWARDING    NONE\r\n");
            b.append("    0  GigabitEthernet0/0/5        DESI  DISCARDING    BPDU-PROTECT\r\n");
            b.append("    0  GigabitEthernet0/0/7        DESI  FORWARDING    NONE\r\n");
        } else {
            b.append("MST ID   Port                      Role  STP State     Protection\r\n");
            b.append("0        GE1/0/1                   ROOT  FORWARDING    NONE\r\n");
            b.append("0        GE1/0/3                   DESI  FORWARDING    NONE\r\n");
            b.append("0        GE1/0/4                   DESI  FORWARDING    NONE\r\n");
            b.append("0        GE1/0/7                   DESI  FORWARDING    NONE\r\n");
        }
        return b.toString();
    }

    static String lldp(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Local Intf              Neighbor Dev            Neighbor Intf             Exptime(s)\r\n");
            b.append("GE0/0/1                 CORE-SW                  GigabitEthernet1/0/24     100\r\n");
            b.append("GE0/0/3                 OFFICE-PC-01            eth0                       93\r\n");
            b.append("GE0/0/7                 AP-3F                    eth0                       87\r\n");
        } else {
            b.append("LLDP neighbor-information of port 1[GigabitEthernet1/0/1]:\r\n");
            b.append("LLDP agent nearest-bridge:\r\n");
            b.append(" LLDP neighbor index : 1\r\n");
            b.append(" Update time         : 0 days, 0 hours, 1 minutes, 12 seconds\r\n");
            b.append(" Chassis ID type     : Chassis component\r\n");
            b.append(" Chassis ID          : 00e0-fc12-3344\r\n");
            b.append(" Port ID type        : Interface name\r\n");
            b.append(" Port ID             : GigabitEthernet1/0/24\r\n");
            b.append(" Time to live        : 100\r\n");
            b.append(" Port description    : To-S5130-Uplink\r\n");
            b.append(" System name         : CORE-SW\r\n");
            b.append("\r\n");
            b.append("LLDP neighbor-information of port 3[GigabitEthernet1/0/3]:\r\n");
            b.append(" LLDP agent nearest-bridge:\r\n");
            b.append(" Chassis ID          : 5489-98ab-0011\r\n");
            b.append(" Port ID             : eth0\r\n");
            b.append(" System name         : OFFICE-PC-01\r\n");
        }
        return b.toString();
    }

    // ================= 硬件 =================

    static String device(boolean huawei, String host) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Slot  Type                Online    Status          SubType\r\n");
            b.append("0     S5720-28X-SI        Present   Normal          -\r\n");
            b.append("\r\nSystem Configuration:\r\n");
            b.append("  Device Name    : ").append(host).append("\r\n");
            b.append("  Device Type    : S5720-28X-SI\r\n");
            b.append("  System Time    : 2027-01-01 09:20:41\r\n");
            b.append("  CPLD Version   : 020a.0007\r\n");
        } else {
            b.append("Slot 1: S5130S-28P-EI\r\n");
            b.append("  Status           : Normal\r\n");
            b.append("  System Mode      : Standard\r\n");
            b.append("  Current BootWare : 149\r\n");
            b.append("  Software Version : 7.1.070, Release 6126P02\r\n");
            b.append("  Device Name      : ").append(host).append("\r\n");
            b.append("  System Time      : 2027-01-01 09:20:41\r\n");
        }
        return b.toString();
    }

    static String fan(boolean huawei) {
        if (huawei) {
            return "FAN  Status   Speed    Mode\r\n"
                    + "1    Normal   37%      AUTO\r\n"
                    + "2    Normal   37%      AUTO\r\n";
        }
        return "Fan  Direction     Status\r\n"
                + "1    Left-to-Right  Normal\r\n"
                + "2    Left-to-Right  Normal\r\n";
    }

    static String power(boolean huawei) {
        if (huawei) {
            return "PowerID  Online  Mode   State        Type            RatedPower\r\n"
                    + "1        Present AC     Supply       PWR-AC-150W     150\r\n"
                    + "2        Absent  -      -            -               -\r\n";
        }
        return "Power  State\r\n"
                + "1      Normal\r\n"
                + "2      Absent\r\n";
    }

    static String environment(boolean huawei) {
        if (huawei) {
            return "Slot  SensorId Temperature(C)    Upper(C)  Lower(C)  State\r\n"
                    + "0     1        33               70        -10       Normal\r\n"
                    + "0     2        35               70        -10       Normal\r\n"
                    + "0     3        31               70        -10       Normal\r\n";
        }
        return "System temperature information (degree centigrade):\r\n"
                + "--------------------------------------------------------------------------\r\n"
                + "Sensor  Temperature    Lower limit    Warning    Alarm    Shutdown\r\n"
                + "1       34             0              65         75       85\r\n"
                + "2       36             0              65         75       85\r\n";
    }

    static String transceiver(boolean huawei) {
        if (huawei) {
            return "Interface GE0/0/25\r\n"
                    + "  Diagnostic information:\r\n"
                    + "  Temperature(°C)      : 38.10\r\n"
                    + "  Voltage(V)           : 3.29\r\n"
                    + "  Bias Current(mA)     : 6.32\r\n"
                    + "  Bias High Threshold(mA): 11.80\r\n"
                    + "  RX Power(dBM)        : -3.12\r\n"
                    + "  TX Power(dBM)        : -2.86\r\n";
        }
        return "GE1/0/25 transceiver information:\r\n"
                + "  Temp(C): 37.50\r\n"
                + "  Voltage(V): 3.28\r\n"
                + "  Bias(mA): 6.28\r\n"
                + "  RX power(dBm): -3.20\r\n"
                + "  TX power(dBm): -2.90\r\n";
    }

    static String cpu(boolean huawei) {
        return huawei
                ? "CPU Usage Stat. Cycle: 60 (Second)\r\n"
                + "CPU Usage            : 7%  Max: 34%\r\n"
                + "CPU Usage Stat. Time : 2027-01-01 09:20:41\r\n"
                + "\r\nCPU utilization for five seconds: 7%/1%; one minute: 6%; five minutes: 6%\r\n"
                : "Slot 1 CPU usage:\r\n  5 sec  : 6%\r\n  1 min  : 5%\r\n  5 min  : 5%\r\n";
    }

    static String memory(boolean huawei) {
        return huawei
                ? "Memory utilization on slot 0:\r\n  Total    : 512 MB\r\n  Used     : 231 MB\r\n"
                + "  Free     : 281 MB\r\n  Usage    : 45%\r\n"
                : "Memory usage:\r\n  Total : 512 MB\r\n  Used  : 208 MB\r\n  Free  : 304 MB\r\n"
                + "  Ratio : 41%\r\n";
    }

    static String users() {
        return "  UserIndex   Line          UserName        HostName        Time        Type\r\n"
                + "  1           con 0         admin           192.168.1.10    17:41:02    Console\r\n"
                + "  2           vty 0         admin           10.10.10.22     18:02:11    SSH\r\n";
    }

    static String logbuffer(boolean huawei) {
        return huawei
                ? "%Dec 31 18:02:11 2026 HUAWEI %%01SHELL/5/LOGIN(l): Failed to login through SSH.\r\n"
                + "%Dec 31 18:02:30 2026 HUAWEI %%01SHELL/5/LOGIN(l): User admin login from 10.10.10.22.\r\n"
                + "%Dec 31 18:05:02 2026 HUAWEI %%01IFNET/4/LINK_STATE(l)[12]: GigabitEthernet0/0/3 turned into UP.\r\n"
                + "%Dec 31 18:11:48 2026 HUAWEI %%01IFNET/4/LINK_STATE(l)[13]: GigabitEthernet0/0/6 turned into DOWN.\r\n"
                : "%Dec 31 18:02:11 2026 H3C SHELL/5/SHELL_LOGIN: Failed to login through SSH.\r\n"
                + "%Dec 31 18:02:30 2026 H3C SHELL/5/SHELL_LOGIN: admin logged in from 10.10.10.22.\r\n"
                + "%Dec 31 18:05:02 2026 H3C IFNET/3/PHY_UPDOWN: Physical state on GE1/0/3 changed to UP.\r\n"
                + "%Dec 31 18:11:48 2026 H3C IFNET/3/PHY_UPDOWN: Physical state on GE1/0/6 changed to DOWN.\r\n";
    }

    static String startup(boolean huawei, String host) {
        if (huawei) {
            return "MainBoard:\r\n"
                    + "  Startup system software:        flash:/s5720-v200r019c10spc500.cc\r\n"
                    + "  Next startup system software:   flash:/s5720-v200r019c10spc500.cc\r\n"
                    + "  Backup system software for next startup: null\r\n"
                    + "  Startup saved-configuration file: flash:/vrpcfg.zip\r\n"
                    + "  Next startup saved-configuration file: flash:/vrpcfg.zip\r\n"
                    + "  Startup license:                null\r\n"
                    + "  Next startup license:           null\r\n"
                    + "  Startup patch package:          null\r\n"
                    + "  Next startup patch package:     null\r\n";
        }
        return "Startup configuration file: flash:/startup.cfg\r\n"
                + "Next startup configuration file: flash:/startup.cfg\r\n"
                + "Startup BootWare: flash:/s5130s_ei-cmw710-boot-r6126p02.bin\r\n"
                + "Startup system software: flash:/s5130s_ei-cmw710-system-r6126p02.bin\r\n"
                + "Next startup system software: flash:/s5130s_ei-cmw710-system-r6126p02.bin\r\n"
                + "Next startup patch file: NULL\r\n";
    }

    // ================= SNMP =================

    static String snmpStatistics(boolean huawei) {
        return huawei
                ? "  1684 Messages delivered to the SNMP entity\r\n"
                + "     5 Messages which were for an unsupported version\r\n"
                + "     0 Messages which used a SNMP community name not known\r\n"
                + "     0 Messages which represented an illegal operation for the community supplied\r\n"
                + "     0 ASN.1 or BER errors in the process of decoding\r\n"
                + "  1679 Messages passed from the SNMP entity\r\n"
                + "     0 SNMP PDUs which had badValue error-status\r\n"
                + "     0 SNMP PDUs which had genErr error-status\r\n"
                + "     0 SNMP PDUs which had noSuchName error-status\r\n"
                + "     0 SNMP PDUs which had tooBig error-status (Maximum packet size 1500)\r\n"
                + " 16544 MIB objects retrieved successfully\r\n"
                + "     2 MIB objects altered successfully\r\n"
                + "    27 GetRequest-PDU accepted and processed\r\n"
                + "    33 GetNextRequest-PDU accepted and processed\r\n"
                : "1684 Messages delivered to the SNMP entity.\r\n"
                + "5 Messages which were for an unsupported version.\r\n"
                + "0 Messages which used a SNMP community name not known.\r\n"
                + "0 Messages which represented an illegal operation for the community supplied.\r\n"
                + "0 ASN.1 or BER errors in the process of decoding.\r\n"
                + "1679 Messages passed from the SNMP entity.\r\n"
                + "0 SNMP PDUs which had badValue error-status.\r\n"
                + "0 SNMP PDUs which had genErr error-status.\r\n"
                + "0 SNMP PDUs which had noSuchName error-status.\r\n"
                + "0 SNMP PDUs which had tooBig error-status (Maximum packet size 1500).\r\n"
                + "16544 MIB objects retrieved successfully.\r\n"
                + "2 MIB objects altered successfully.\r\n"
                + "27 GetRequest-PDU accepted and processed.\r\n"
                + "33 GetNextRequest-PDU accepted and processed.\r\n";
    }

    /** display snmp-agent trap-list：模块告警开关 */
    static String snmpTrapList(boolean huawei) {
        StringBuilder b = new StringBuilder();
        if (huawei) {
            b.append("Trap status of the feature:\r\n");
            b.append("  snmp             : enabled\r\n");
            b.append("  arp              : enabled\r\n");
            b.append("  stp              : enabled\r\n");
            b.append("  lldp             : enabled\r\n");
            b.append("  ifnet            : enabled\r\n");
            b.append("  entity           : enabled\r\n");
            b.append("  mib              : enabled\r\n");
            b.append("  vlan             : disabled\r\n");
        } else {
            b.append("Trap name                        Status\r\n");
            b.append("standard                         enabled\r\n");
            b.append("arp                              enabled\r\n");
            b.append("stp                              enabled\r\n");
            b.append("lldp                             enabled\r\n");
            b.append("ifmgr                            enabled\r\n");
            b.append("snmp                             enabled\r\n");
            b.append("vlan                             disabled\r\n");
        }
        return b.toString();
    }

    /** display snmp-agent mib-view */
    static String snmpMibView(boolean huawei) {
        StringBuilder b = new StringBuilder();
        String[] views = {"ViewDefault", "iso", "alliso"};
        String[] trees = {"internet", "iso", "1.3.6.1"};
        for (int i = 0; i < views.length; i++) {
            b.append("View name: ").append(views[i]).append("\r\n");
            b.append("MIB Subtree: ").append(trees[i]).append("\r\n");
            b.append("Subtree mask: ").append(i == 0 ? "80" : "FF").append("(Hex)\r\n");
            b.append("Storage-type: nonVolatile\r\n");
            b.append("View Type: included\r\n");
            b.append("View status: active\r\n");
            if (i < views.length - 1) b.append("\r\n");
        }
        return b.toString();
    }

    static String snmpStatus(boolean huawei) {
        return huawei
                ? "SNMP agent status: enabled\r\n"
                + "SNMP version: SNMPv3\r\n"
                + "SNMP UDP port: 161\r\n"
                : "SNMP agent status: enabled\r\n"
                + "SNMP version: v3\r\n"
                + "SNMP UDP port: 161\r\n";
    }

    /** display snmp-agent trap queue / 队列 */
    static String snmpTrapQueue(boolean huawei) {
        return huawei
                ? "Trap queue size: 120\r\nTrap queue used: 0\r\nTrap queue free: 120\r\n"
                + "Trap queue aging time: 300s\r\n"
                : "Trap queue size: 100\r\nTrap queue current size: 0\r\n"
                + "Trap queue maximum size: 100\r\nTrap life time: 300s\r\n";
    }
}
