"""Export dreMaz/AnimeMangaInpainting (lama_large_512px.ckpt, MIT) to the ONNX contract of OnnxLamaEngine.

Generator layout follows advimman/lama (Apache-2.0). torch.fft has no usable ONNX export here,
so the real 2D FFT is written as matrix multiplications (ortho norm, fixed 512x512 input).
"""
import math, sys
import numpy as np
import torch
from torch import nn


def rfft2(x):
    h, w = x.shape[-2], x.shape[-1]
    k = torch.arange(w // 2 + 1, dtype=torch.float32)[None, :]
    a = -2 * math.pi * torch.arange(w, dtype=torch.float32)[:, None] * k / w
    re, im = x @ (torch.cos(a) / math.sqrt(w)), x @ (torch.sin(a) / math.sqrt(w))
    n = torch.arange(h, dtype=torch.float32)
    b = -2 * math.pi * n[:, None] * n[None, :] / h
    c, s = torch.cos(b) / math.sqrt(h), torch.sin(b) / math.sqrt(h)
    return c @ re - s @ im, s @ re + c @ im


def irfft2(re, im, h, w):
    n = torch.arange(h, dtype=torch.float32)
    b = 2 * math.pi * n[:, None] * n[None, :] / h
    c, s = torch.cos(b) / math.sqrt(h), torch.sin(b) / math.sqrt(h)
    re, im = c @ re - s @ im, s @ re + c @ im
    k = torch.arange(w // 2 + 1, dtype=torch.float32)[:, None]
    weight = torch.full_like(k, 2.0)
    weight[0] = 1.0
    weight[-1] = 1.0  # w is even: DC and Nyquist appear once
    a = 2 * math.pi * k * torch.arange(w, dtype=torch.float32)[None, :] / w
    return re @ (weight * torch.cos(a) / math.sqrt(w)) - im @ (weight * torch.sin(a) / math.sqrt(w))


class FourierUnit(nn.Module):
    def __init__(self, ch):
        super().__init__()
        self.conv_layer = nn.Conv2d(ch * 2, ch * 2, 1, bias=False)
        self.bn = nn.BatchNorm2d(ch * 2)

    def forward(self, x):
        b, c, h, w = x.shape
        re, im = rfft2(x)
        f = torch.stack((re, im), dim=2).reshape(b, c * 2, h, w // 2 + 1)
        f = torch.relu(self.bn(self.conv_layer(f))).reshape(b, c, 2, h, w // 2 + 1)
        return irfft2(f[:, :, 0], f[:, :, 1], h, w)


class SpectralTransform(nn.Module):
    def __init__(self, cin, cout):
        super().__init__()
        self.conv1 = nn.Sequential(nn.Conv2d(cin, cout // 2, 1, bias=False), nn.BatchNorm2d(cout // 2), nn.ReLU())
        self.fu = FourierUnit(cout // 2)
        self.conv2 = nn.Conv2d(cout // 2, cout, 1, bias=False)

    def forward(self, x):
        x = self.conv1(x)
        return self.conv2(x + self.fu(x))


class FFC(nn.Module):
    """Convolution with a local and a global (spectral) branch, plus BatchNorm and ReLU."""

    def __init__(self, cin, cout, k, gin, gout, stride=1, pad=0):
        super().__init__()
        ig, og = int(cin * gin), int(cout * gout)
        il, ol = cin - ig, cout - og
        conv = lambda a, b: nn.Conv2d(a, b, k, stride, pad, bias=False, padding_mode="reflect") if a and b else None
        self.ffc = nn.Module()
        self.ffc.convl2l, self.ffc.convl2g, self.ffc.convg2l = conv(il, ol), conv(il, og), conv(ig, ol)
        self.ffc.convg2g = SpectralTransform(ig, og) if ig and og else None
        self.bn_l = nn.BatchNorm2d(ol) if ol else None
        self.bn_g = nn.BatchNorm2d(og) if og else None

    def forward(self, x):
        xl, xg = x if isinstance(x, tuple) else (x, None)
        f = self.ffc
        ol = f.convl2l(xl)
        if f.convg2l is not None:
            ol = ol + f.convg2l(xg)
        ol = torch.relu(self.bn_l(ol))
        if self.bn_g is None:
            return ol, None
        og = f.convl2g(xl)
        if f.convg2g is not None:
            og = og + f.convg2g(xg)
        return ol, torch.relu(self.bn_g(og))


class Block(nn.Module):
    def __init__(self, dim):
        super().__init__()
        self.conv1 = FFC(dim, dim, 3, 0.75, 0.75, pad=1)
        self.conv2 = FFC(dim, dim, 3, 0.75, 0.75, pad=1)

    def forward(self, x):
        l, g = self.conv2(self.conv1(x))
        return x[0] + l, x[1] + g


class Concat(nn.Module):
    def forward(self, x):
        return torch.cat(x, dim=1)


def generator(blocks):
    m = [nn.ReflectionPad2d(3), FFC(4, 64, 7, 0, 0),
         FFC(64, 128, 3, 0, 0, 2, 1), FFC(128, 256, 3, 0, 0, 2, 1), FFC(256, 512, 3, 0, 0.75, 2, 1)]
    m += [Block(512) for _ in range(blocks)] + [Concat()]
    for c in (512, 256, 128):
        m += [nn.ConvTranspose2d(c, c // 2, 3, 2, 1, 1), nn.BatchNorm2d(c // 2), nn.ReLU()]
    m += [nn.ReflectionPad2d(3), nn.Conv2d(64, 3, 7), nn.Sigmoid()]
    net = nn.Module()
    net.model = nn.Sequential(*m)
    return net


class Wrapper(nn.Module):
    def __init__(self, net):
        super().__init__()
        self.net = net

    def forward(self, image, mask):
        out = self.net.model(torch.cat((image * (1 - mask), mask), dim=1))
        return out * mask + image * (1 - mask)


def main(ckpt, target):
    x = torch.rand(1, 2, 64, 64)
    ref = torch.fft.rfftn(x, dim=(-2, -1), norm="ortho")
    re, im = rfft2(x)
    assert torch.allclose(re, ref.real, atol=1e-4) and torch.allclose(im, ref.imag, atol=1e-4), "rfft2"
    back = torch.fft.irfftn(ref * (0.5 + 0.2j), s=(64, 64), dim=(-2, -1), norm="ortho")
    scaled = ref * (0.5 + 0.2j)
    assert torch.allclose(irfft2(scaled.real, scaled.imag, 64, 64), back, atol=1e-4), "irfft2"

    data = torch.load(ckpt, map_location="cpu", weights_only=True)
    state = data.get("gen_state_dict", data.get("state_dict", data))
    state = {k.removeprefix("generator."): v for k, v in state.items()}
    blocks = sum(1 for k in state if k.endswith(".conv1.ffc.convl2l.weight"))
    print("resnet blocks:", blocks)
    net = generator(blocks)
    net.load_state_dict(state, strict=True)
    model = Wrapper(net).eval()

    image = torch.linspace(0.2, 0.8, 512).repeat(1, 3, 512, 1)
    mask = torch.zeros(1, 1, 512, 512)
    mask[..., 200:300, 200:300] = 1
    with torch.no_grad():
        expected = model(image, mask)
        torch.onnx.export(model, (image, mask), target, input_names=["image", "mask"],
                          output_names=["output"], opset_version=17, do_constant_folding=True)

    import onnxruntime as ort
    got = ort.InferenceSession(target, providers=["CPUExecutionProvider"]).run(
        None, {"image": image.numpy(), "mask": mask.numpy()})[0]
    drift = float(np.abs(got - expected.numpy()).max())
    fill = float((expected - image).abs()[..., 200:300, 200:300].mean())
    print(f"onnx vs torch max diff {drift:.5f}; gradient fill error {fill:.4f}")
    assert drift < 0.01, "ONNX output differs from PyTorch"
    assert fill < 0.08, "model does not reconstruct a plain gradient, check the weights mapping"


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
