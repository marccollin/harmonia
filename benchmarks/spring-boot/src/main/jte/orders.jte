@import dev.harmonia.benchmarks.spring.BenchmarkPage
@param BenchmarkPage page
<!DOCTYPE html>
<html lang="en">
<head><meta charset="UTF-8"><title>${page.title()}</title></head>
<body>
<h1>${page.title()}</h1>
<table><thead><tr><th>Number</th><th>Customer</th><th>Total</th><th>Status</th></tr></thead><tbody>
@for(var order : page.orders())
<tr data-order="${order.number()}">
<td>${order.number()}</td>
<td>${order.customer()}</td>
<td>${order.total()}</td>
<td>@if(order.delayed())<strong>${order.status()}</strong>@else<span>${order.status()}</span>@endif</td>
</tr>
@endfor
</tbody></table>
</body></html>
