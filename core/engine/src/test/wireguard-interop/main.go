// Serwer do testu zgodności: oryginalny wireguard-go ze stosem sieciowym w pamięci (bez uprawnień administratora).
// Za tunelem (10.77.0.1) działają: echo UDP na porcie 7 i "strumień" UDP na porcie 9 (tyle pakietów, o ile poprosi klient).
// Użycie: interop <port> <klucz prywatny hex> <klucz publiczny klienta hex> <klucz wspólny hex>
package main

import (
	"encoding/binary"
	"fmt"
	"net/netip"
	"os"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

func must(err error) {
	if err != nil {
		panic(err)
	}
}

func main() {
	addr := netip.MustParseAddr("10.77.0.1")
	tun, tnet, err := netstack.CreateNetTUN([]netip.Addr{addr}, nil, 1420)
	must(err)
	dev := device.NewDevice(tun, conn.NewDefaultBind(), device.NewLogger(device.LogLevelError, ""))
	// Najpierw start, potem port: zdarzenie „interfejs działa” startuje urządzenie w tle i mogłoby zająć losowy port po naszej konfiguracji.
	must(dev.Up())
	must(dev.IpcSet(fmt.Sprintf("private_key=%s\nlisten_port=%s\npublic_key=%s\npreshared_key=%s\nallowed_ip=10.77.0.2/32\n",
		os.Args[2], os.Args[1], os.Args[3], os.Args[4])))

	echo, err := tnet.ListenUDPAddrPort(netip.AddrPortFrom(addr, 7))
	must(err)
	flood, err := tnet.ListenUDPAddrPort(netip.AddrPortFrom(addr, 9))
	must(err)
	go func() {
		buf := make([]byte, 2000)
		for {
			_, from, err := flood.ReadFrom(buf)
			must(err)
			n := binary.BigEndian.Uint32(buf)
			out := make([]byte, 1392)
			for i := uint32(0); i < n; i++ {
				binary.BigEndian.PutUint32(out, i)
				flood.WriteTo(out, from)
			}
		}
	}()
	fmt.Println("ready")
	buf := make([]byte, 2000)
	for {
		n, from, err := echo.ReadFrom(buf)
		must(err)
		echo.WriteTo(buf[:n], from)
	}
}
